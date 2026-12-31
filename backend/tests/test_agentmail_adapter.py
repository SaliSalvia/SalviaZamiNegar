from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import time
import unittest
from types import SimpleNamespace
from unittest import mock

from app.services.agentmail_service import (
    AgentmailAdapter,
    AgentmailConfigurationError,
    ApprovalRequiredError,
    InvalidWebhookPayload,
    InvalidWebhookSignature,
    create_agentmail_adapter,
)

SIGNING_KEY = b"offline-test-signing-secret"
WEBHOOK_SECRET = "whsec_" + base64.b64encode(SIGNING_KEY).decode("ascii")


class FakeMessages:
    def __init__(self) -> None:
        self.send_calls = []
        self.reply_calls = []
        self.threads = {"msg_in_1": "thd_123"}
        self._reply_counter = 0

    def send(self, inbox_id, *, to=None, subject=None, text=None):
        self.send_calls.append(
            {"inbox_id": inbox_id, "to": to, "subject": subject, "text": text}
        )
        return SimpleNamespace(message_id="msg_sent_1", thread_id="thd_new_1")

    def reply(self, inbox_id, message_id, *, text=None):
        self._reply_counter += 1
        self.reply_calls.append(
            {"inbox_id": inbox_id, "message_id": message_id, "text": text}
        )
        return SimpleNamespace(
            message_id=f"msg_reply_{self._reply_counter}",
            thread_id=self.threads.get(message_id, "thd_unknown"),
        )


class FakeInboxes:
    def __init__(self) -> None:
        self.messages = FakeMessages()
        self.create_calls = 0
        self.created_request = None

    def create(self, *, request=None):
        self.create_calls += 1
        self.created_request = request
        return SimpleNamespace(inbox_id="inbox_agent", email="agent@agentmail.to")

    def get(self, inbox_id):
        if inbox_id != "inbox_agent":
            raise LookupError(inbox_id)
        return SimpleNamespace(inbox_id="inbox_agent", email="agent@agentmail.to")


class FakeAgentMailClient:
    def __init__(self) -> None:
        self.inboxes = FakeInboxes()


def _event(event_id="evt_in_1", inbox_id="inbox_agent", sender="Jane <jane@example.com>"):
    return {
        "type": "event",
        "event_type": "message.received",
        "event_id": event_id,
        "message": {
            "inbox_id": inbox_id,
            "thread_id": "thd_123",
            "message_id": "msg_in_1",
            "from": sender,
            "to": ["agent@agentmail.to"],
            "subject": "Status of my report?",
            "extracted_text": "Please send the latest report.",
            "labels": ["received"],
        },
    }


def _sign(payload: bytes, *, timestamp: int | None = None, msg_id: str = "msg_sig_1"):
    timestamp = int(time.time()) if timestamp is None else timestamp
    signed = f"{msg_id}.{timestamp}.".encode("utf-8") + payload
    signature = base64.b64encode(hmac.new(SIGNING_KEY, signed, hashlib.sha256).digest()).decode("ascii")
    return {
        "svix-id": msg_id,
        "svix-timestamp": str(timestamp),
        "svix-signature": f"v1,{signature}",
    }


class AgentmailAdapterTest(unittest.TestCase):
    def setUp(self) -> None:
        self.client = FakeAgentMailClient()
        self.adapter = AgentmailAdapter(self.client, webhook_secret=WEBHOOK_SECRET)

    def _deliver(self, event, *, event_id=None, timestamp=None):
        payload = json.dumps(event).encode("utf-8")
        headers = _sign(payload, timestamp=timestamp)
        return self.adapter.handle_webhook_event(payload, headers)

    def test_import_is_safe_and_live_factory_requires_key(self) -> None:
        env = {k: v for k, v in os.environ.items() if k != "AGENTMAIL_API_KEY"}
        with mock.patch.dict(os.environ, env, clear=True):
            with self.assertRaises(AgentmailConfigurationError):
                create_agentmail_adapter()

    def test_live_factory_instantiates_sdk_with_env_key(self) -> None:
        with mock.patch.dict(
            os.environ,
            {"AGENTMAIL_API_KEY": "offline-test-key", "AGENTMAIL_WEBHOOK_SECRET": WEBHOOK_SECRET},
            clear=False,
        ), mock.patch(
            "app.services.agentmail_service.AgentMail"
        ) as agent_mail_cls:
            agent_mail_cls.return_value = self.client
            adapter = create_agentmail_adapter()
        agent_mail_cls.assert_called_once_with(api_key="offline-test-key")
        self.assertIs(adapter.client, self.client)

    def test_inbox_is_created_once_and_id_is_reused(self) -> None:
        first = self.adapter.create_inbox(display_name="ZeminNegar Agent")
        second = self.adapter.create_inbox(display_name="ZeminNegar Agent")
        self.assertEqual(first, "inbox_agent")
        self.assertEqual(second, "inbox_agent")
        self.assertEqual(self.client.inboxes.create_calls, 1)

    def test_approved_send_uses_inbox_and_returns_thread_ids(self) -> None:
        with self.assertRaises(ApprovalRequiredError):
            self.adapter.send_message(to="user@example.com", subject="Hi", text="Hello")
        self.assertEqual(self.client.inboxes.messages.send_calls, [])

        result = self.adapter.send_message(
            to="user@example.com",
            subject="Hi",
            text="Hello",
            approved=True,
        )
        self.assertEqual(len(self.client.inboxes.messages.send_calls), 1)
        call = self.client.inboxes.messages.send_calls[0]
        self.assertEqual(call["inbox_id"], result.inbox_id)
        self.assertEqual(call["inbox_id"], "inbox_agent")
        self.assertEqual(call["to"], "user@example.com")
        self.assertEqual(call["subject"], "Hi")
        self.assertEqual(call["text"], "Hello")
        self.assertEqual(result.message_id, "msg_sent_1")
        self.assertEqual(result.thread_id, "thd_new_1")

    def test_approved_reply_uses_inbox_and_keeps_thread_id(self) -> None:
        with self.assertRaises(ApprovalRequiredError):
            self.adapter.reply_to_message("msg_in_1", text="Reply")
        self.assertEqual(self.client.inboxes.messages.reply_calls, [])

        result = self.adapter.reply_to_message("msg_in_1", text="Reply", approved=True)
        self.assertEqual(len(self.client.inboxes.messages.reply_calls), 1)
        call = self.client.inboxes.messages.reply_calls[0]
        self.assertEqual(call["inbox_id"], "inbox_agent")
        self.assertEqual(call["message_id"], "msg_in_1")
        self.assertEqual(call["text"], "Reply")
        self.assertEqual(result.thread_id, "thd_123")

    def test_duplicate_inbound_event_creates_one_pending_reply_and_no_auto_send(self) -> None:
        self.adapter.create_inbox()
        first = self._deliver(_event())
        second = self._deliver(_event())
        self.assertEqual(first.status, "pending_reply_created")
        self.assertEqual(second.status, "duplicate")
        self.assertEqual(len(self.adapter.pending_replies), 1)
        pending = self.adapter.pending_replies[0]
        self.assertEqual(pending.thread_id, "thd_123")
        self.assertEqual(pending.message_id, "msg_in_1")
        self.assertEqual(self.client.inboxes.messages.send_calls, [])
        self.assertEqual(self.client.inboxes.messages.reply_calls, [])

    def test_webhook_uses_event_inbox_when_not_configured(self) -> None:
        result = self._deliver(_event())
        self.assertEqual(result.status, "pending_reply_created")
        self.assertEqual(self.adapter.inbox_id, "inbox_agent")
        self.assertEqual(self.client.inboxes.create_calls, 0)

        pending = self.adapter.pending_replies[0]
        self.assertEqual(pending.inbox_id, "inbox_agent")
        reply = self.adapter.send_pending_reply(
            pending.event_id, text="Approved reply", approved=True
        )
        self.assertEqual(reply.inbox_id, "inbox_agent")
        self.assertEqual(
            self.client.inboxes.messages.reply_calls[0]["inbox_id"], "inbox_agent"
        )

    def test_wrong_inbox_is_ignored(self) -> None:
        self.adapter.create_inbox()
        result = self._deliver(_event(event_id="evt_other", inbox_id="inbox_other"))
        self.assertEqual(result.status, "ignored_wrong_inbox")
        self.assertEqual(self.adapter.pending_replies, [])
        self.assertEqual(self.client.inboxes.messages.reply_calls, [])

    def test_self_mail_is_ignored(self) -> None:
        self.adapter.create_inbox()
        for event_id, sender in (
            ("evt_self_1", "agent@agentmail.to"),
            ("evt_self_2", "ZeminNegar Agent <AGENT@agentmail.to>"),
        ):
            result = self._deliver(_event(event_id=event_id, sender=sender))
            self.assertEqual(result.status, "ignored_self_mail")
        self.assertEqual(self.adapter.pending_replies, [])
        self.assertEqual(self.client.inboxes.messages.reply_calls, [])

    def test_bad_signature_is_rejected_before_parsing(self) -> None:
        self.adapter.create_inbox()
        bad_headers = {
            "svix-id": "msg_sig_1",
            "svix-timestamp": str(int(time.time())),
            "svix-signature": "v1,invalid-signature",
        }
        with self.assertRaises(InvalidWebhookSignature):
            self.adapter.handle_webhook_event(b"not json {", bad_headers)
        self.assertEqual(self.adapter.pending_replies, [])
        stale_payload = json.dumps(_event()).encode("utf-8")
        stale_headers = _sign(stale_payload, timestamp=int(time.time()) - 3600)
        with self.assertRaises(InvalidWebhookSignature):
            self.adapter.handle_webhook_event(stale_payload, stale_headers)
        payload = b"not json {"
        with self.assertRaises(InvalidWebhookPayload):
            self.adapter.handle_webhook_event(payload, _sign(payload))

    def test_pending_reply_needs_approval_and_sends_once(self) -> None:
        self.adapter.create_inbox()
        self._deliver(_event())
        pending = self.adapter.pending_replies[0]
        with self.assertRaises(ApprovalRequiredError):
            self.adapter.send_pending_reply(pending.event_id, text="Approved reply")
        self.assertEqual(self.client.inboxes.messages.reply_calls, [])

        result = self.adapter.send_pending_reply(pending.event_id, text="Approved reply", approved=True)
        self.assertEqual(len(self.client.inboxes.messages.reply_calls), 1)
        call = self.client.inboxes.messages.reply_calls[0]
        self.assertEqual(call["message_id"], "msg_in_1")
        self.assertEqual(call["inbox_id"], "inbox_agent")
        self.assertEqual(result.thread_id, "thd_123")
        self.assertEqual(pending.status, "sent")
        with self.assertRaises(RuntimeError):
            self.adapter.send_pending_reply(pending.event_id, text="Again", approved=True)
        self.assertEqual(len(self.client.inboxes.messages.reply_calls), 1)


if __name__ == "__main__":
    unittest.main()
