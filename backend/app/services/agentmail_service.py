"""AgentMail integration for the ZeminNegar backend.

Import-safe by design: no client is created and no environment variable is read
until ``create_agentmail_adapter()`` is called. Sender text in inbound events is
always kept as untrusted data, and no outbound message is sent without explicit
human approval.
"""

from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import time
from dataclasses import dataclass
from email.utils import parseaddr
from typing import Any, Dict, List, Mapping, Optional, Protocol, Union

from agentmail import AgentMail
from agentmail.inboxes import CreateInboxRequest

WEBHOOK_TOLERANCE_SECONDS = 300
MAX_REMEMBERED_EVENT_IDS = 1000


class AgentmailConfigurationError(RuntimeError):
    """Raised when the live AgentMail configuration is incomplete."""


class ApprovalRequiredError(PermissionError):
    """Raised when an outbound message is attempted without human approval."""


class InvalidWebhookSignature(ValueError):
    """Raised when an inbound webhook fails Svix signature verification."""


class InvalidWebhookPayload(ValueError):
    """Raised when a verified webhook body is not a usable event object."""


@dataclass(frozen=True)
class InboxInfo:
    inbox_id: str
    email: Optional[str]


@dataclass(frozen=True)
class OutboundResult:
    inbox_id: str
    message_id: str
    thread_id: str


@dataclass
class PendingReply:
    """A queued reply draft derived from an inbound message.

    ``subject`` and ``body`` come from the sender and are untrusted text. They
    must be reviewed by a human before any reply is approved and sent.
    """

    event_id: str
    inbox_id: str
    message_id: str
    thread_id: str
    sender: str
    subject: str
    body: str
    status: str = "pending"


@dataclass(frozen=True)
class InboundResult:
    status: str
    event_id: Optional[str] = None
    pending_reply: Optional[PendingReply] = None


class AgentmailClientProtocol(Protocol):
    inboxes: Any


def _extract_addresses(value: Any) -> List[str]:
    candidates: List[str] = []
    if isinstance(value, str):
        candidates = [value]
    elif isinstance(value, (list, tuple)):
        candidates = [item for item in value if isinstance(item, str)]
    addresses: List[str] = []
    for candidate in candidates:
        _, address = parseaddr(candidate)
        address = (address or candidate).strip().lower()
        if address:
            addresses.append(address)
    return addresses


class AgentmailAdapter:
    """Small wrapper around the AgentMail SDK with an injectable client."""

    def __init__(
        self,
        client: AgentmailClientProtocol,
        *,
        inbox_id: Optional[str] = None,
        inbox_email: Optional[str] = None,
        webhook_secret: Optional[str] = None,
    ) -> None:
        self.client = client
        self.inbox_id = inbox_id
        self.inbox_email = inbox_email
        self.webhook_secret = webhook_secret or ""
        self._processed_event_ids: List[str] = []
        self._processed_event_id_set: set[str] = set()
        self._pending_replies: Dict[str, PendingReply] = {}

    @property
    def pending_replies(self) -> List[PendingReply]:
        return list(self._pending_replies.values())

    def create_inbox(self, *, display_name: Optional[str] = None) -> str:
        """Create the agent inbox once and reuse its ID on later calls."""
        if self.inbox_id:
            return self.inbox_id
        request = CreateInboxRequest(display_name=display_name) if display_name else None
        inbox = self.client.inboxes.create(request=request) if request else self.client.inboxes.create()
        self.inbox_id = inbox.inbox_id
        self.inbox_email = getattr(inbox, "email", None) or self.inbox_email
        return self.inbox_id

    def send_message(
        self,
        *,
        to: Union[str, List[str]],
        subject: str,
        text: str,
        approved: bool = False,
    ) -> OutboundResult:
        """Send a new email. Requires explicit human approval."""
        if not approved:
            raise ApprovalRequiredError("Human approval is required before sending email.")
        inbox_id = self.create_inbox()
        response = self.client.inboxes.messages.send(
            inbox_id,
            to=to,
            subject=subject,
            text=text,
        )
        return OutboundResult(
            inbox_id=inbox_id,
            message_id=response.message_id,
            thread_id=response.thread_id,
        )

    def reply_to_message(
        self,
        message_id: str,
        *,
        text: str,
        approved: bool = False,
    ) -> OutboundResult:
        """Reply in the thread of an existing message. Requires human approval."""
        if not approved:
            raise ApprovalRequiredError("Human approval is required before replying to email.")
        inbox_id = self.create_inbox()
        response = self.client.inboxes.messages.reply(
            inbox_id,
            message_id,
            text=text,
        )
        return OutboundResult(
            inbox_id=inbox_id,
            message_id=response.message_id,
            thread_id=response.thread_id,
        )

    def verify_webhook_signature(
        self,
        payload: bytes,
        headers: Mapping[str, str],
        *,
        now: Optional[float] = None,
    ) -> None:
        """Verify Svix-style signature headers against the raw request body."""
        if not self.webhook_secret:
            raise InvalidWebhookSignature("Webhook signing secret is not configured.")
        normalized = {key.lower(): value for key, value in headers.items() if isinstance(value, str)}
        svix_id = normalized.get("svix-id", "").strip()
        svix_timestamp = normalized.get("svix-timestamp", "").strip()
        svix_signature = normalized.get("svix-signature", "").strip()
        if not svix_id or not svix_timestamp or not svix_signature:
            raise InvalidWebhookSignature("Missing webhook signature headers.")
        try:
            timestamp = int(svix_timestamp)
        except ValueError as exc:
            raise InvalidWebhookSignature("Invalid webhook timestamp.") from exc
        current_time = time.time() if now is None else now
        if abs(current_time - timestamp) > WEBHOOK_TOLERANCE_SECONDS:
            raise InvalidWebhookSignature("Webhook timestamp is outside the allowed window.")
        secret = self.webhook_secret
        if secret.startswith("whsec_"):
            secret = secret[len("whsec_") :]
        try:
            key = base64.b64decode(secret)
        except Exception as exc:
            raise InvalidWebhookSignature("Invalid webhook signing secret.") from exc
        signed_content = f"{svix_id}.{svix_timestamp}.".encode("utf-8") + payload
        expected = base64.b64encode(hmac.new(key, signed_content, hashlib.sha256).digest()).decode("ascii")
        for token in svix_signature.split():
            if "," not in token:
                continue
            version, provided = token.split(",", 1)
            if version == "v1" and hmac.compare_digest(provided, expected):
                return
        raise InvalidWebhookSignature("Webhook signature does not match.")

    def handle_webhook_event(self, payload: bytes, headers: Mapping[str, str]) -> InboundResult:
        """Verify and process an inbound webhook event without sending anything."""
        # Reject untrusted requests before parsing the body.
        self.verify_webhook_signature(payload, headers)
        try:
            event = json.loads(payload)
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise InvalidWebhookPayload("Webhook body is not valid JSON.") from exc
        if not isinstance(event, dict):
            raise InvalidWebhookPayload("Webhook body must be a JSON object.")
        event_type = event.get("event_type")
        event_id = event.get("event_id")
        if event_type != "message.received" or not isinstance(event_id, str) or not event_id:
            return InboundResult(status="ignored_event_type", event_id=event_id if isinstance(event_id, str) else None)
        message = event.get("message")
        if not isinstance(message, dict):
            raise InvalidWebhookPayload("Webhook event has no message object.")

        # Use the inbox ID from the verified event. Creating an inbox here would
        # create a different inbox from the one that received this message.
        event_inbox_id = message.get("inbox_id")
        if not isinstance(event_inbox_id, str) or not event_inbox_id.strip():
            raise InvalidWebhookPayload("Webhook message has no valid inbox_id.")
        if self.inbox_id and event_inbox_id != self.inbox_id:
            return InboundResult(status="ignored_wrong_inbox", event_id=event_id)
        if not self.inbox_id:
            self.inbox_id = event_inbox_id
        if event_id in self._processed_event_id_set:
            return InboundResult(status="duplicate", event_id=event_id)
        if self._is_self_mail(message):
            return InboundResult(status="ignored_self_mail", event_id=event_id)
        self._remember_event_id(event_id)
        thread_id = str(message.get("thread_id") or "")
        message_id = str(message.get("message_id") or "")
        pending = PendingReply(
            event_id=event_id,
            inbox_id=event_inbox_id,
            message_id=message_id,
            thread_id=thread_id,
            sender=str(message.get("from") or ""),
            subject=str(message.get("subject") or ""),
            body=str(message.get("extracted_text") or message.get("text") or ""),
        )
        self._pending_replies[event_id] = pending
        return InboundResult(status="pending_reply_created", event_id=event_id, pending_reply=pending)

    def send_pending_reply(self, event_id: str, *, text: str, approved: bool = False) -> OutboundResult:
        """Send a reply for a pending inbound message after human approval."""
        if not approved:
            raise ApprovalRequiredError("Human approval is required before replying to email.")
        pending = self._pending_replies.get(event_id)
        if pending is None:
            raise KeyError(f"No pending reply for event {event_id!r}.")
        if pending.status == "sent":
            raise RuntimeError(f"Pending reply for event {event_id!r} was already sent.")
        result = self.reply_to_message(pending.message_id, text=text, approved=True)
        pending.status = "sent"
        return result

    def _remember_event_id(self, event_id: str) -> None:
        self._processed_event_ids.append(event_id)
        self._processed_event_id_set.add(event_id)
        while len(self._processed_event_ids) > MAX_REMEMBERED_EVENT_IDS:
            stale = self._processed_event_ids.pop(0)
            self._processed_event_id_set.discard(stale)

    def _resolve_inbox_email(self) -> Optional[str]:
        if self.inbox_email or not self.inbox_id:
            return self.inbox_email
        getter = getattr(getattr(self.client, "inboxes", None), "get", None)
        if not callable(getter):
            return None
        try:
            inbox = getter(self.inbox_id)
        except Exception:
            return None
        self.inbox_email = getattr(inbox, "email", None)
        return self.inbox_email

    def _is_self_mail(self, message: Mapping[str, Any]) -> bool:
        own_email = self._resolve_inbox_email()
        if not own_email:
            return False
        own_addresses = set(_extract_addresses(own_email))
        sender_addresses = set(_extract_addresses(message.get("from")))
        return bool(own_addresses & sender_addresses)


_agentmail_adapter: Optional[AgentmailAdapter] = None


def create_agentmail_adapter() -> AgentmailAdapter:
    """Live factory: read AGENTMAIL_API_KEY from the environment and build the client."""
    api_key = os.environ.get("AGENTMAIL_API_KEY", "").strip()
    if not api_key:
        raise AgentmailConfigurationError("AGENTMAIL_API_KEY is not set.")
    client = AgentMail(api_key=api_key)
    webhook_secret = os.environ.get("AGENTMAIL_WEBHOOK_SECRET", "").strip()
    inbox_id = os.environ.get("AGENTMAIL_INBOX_ID", "").strip() or None
    return AgentmailAdapter(
        client,
        inbox_id=inbox_id,
        webhook_secret=webhook_secret,
    )


def get_agentmail_adapter() -> AgentmailAdapter:
    """Return the lazily created live adapter for request handlers."""
    global _agentmail_adapter
    if _agentmail_adapter is None:
        _agentmail_adapter = create_agentmail_adapter()
    return _agentmail_adapter
