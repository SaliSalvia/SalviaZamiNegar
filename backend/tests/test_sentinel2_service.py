from __future__ import annotations

import unittest
from datetime import datetime, timezone
from types import SimpleNamespace
from unittest import mock

from app.services.sentinel2_service import _search_scenes


class Sentinel2CloudCoverTests(unittest.TestCase):
    def _item(self, item_id: str, cloud_cover):
        properties = {} if cloud_cover is ... else {"eo:cloud_cover": cloud_cover}
        return SimpleNamespace(
            id=item_id,
            properties=properties,
            datetime=datetime(2026, 12, 31, tzinfo=timezone.utc),
        )

    def _search(self, client, max_items=20):
        return _search_scenes(
            client,
            {"type": "Polygon", "coordinates": []},
            datetime(2026, 1, 1, tzinfo=timezone.utc),
            datetime(2026, 12, 31, tzinfo=timezone.utc),
            max_cloud=30.0,
            max_items=max_items,
        )

    def test_unknown_and_invalid_cloud_cover_are_rejected(self):
        items = [
            self._item("missing", ...),
            self._item("null", None),
            self._item("nan", float("nan")),
            self._item("infinite", float("inf")),
            self._item("negative", -1.0),
            self._item("over-range", 101.0),
            self._item("valid", 12.5),
        ]
        client = mock.Mock()
        client.search.return_value.items.return_value = items

        selected = self._search(client)

        self.assertEqual([item.id for item in selected], ["valid"])

    def test_no_scenes_when_all_cloud_metadata_is_unknown(self):
        client = mock.Mock()
        client.search.return_value.items.return_value = [
            self._item("missing", ...),
            self._item("null", None),
        ]

        self.assertEqual(self._search(client), [])

    def test_fallback_search_applies_same_cloud_validation(self):
        items = [self._item("unknown", None), self._item("clear", 5.0)]
        client = mock.Mock()
        client.search.side_effect = [
            RuntimeError("query extension unsupported"),
            SimpleNamespace(items=lambda: items),
        ]

        selected = self._search(client)

        self.assertEqual([item.id for item in selected], ["clear"])
        self.assertEqual(client.search.call_count, 2)

    def test_fallback_search_finds_valid_scene_beyond_max_items(self):
        # The unfiltered STAC response may require another page before a usable
        # scene appears. The fallback must not reuse the strict search item cap.
        items = [
            self._item("cloudy-1", 85.0),
            self._item("cloudy-2", 72.0),
            self._item("cloudy-3", 61.0),
            self._item("later-clear", 12.0),
        ]
        client = mock.Mock()
        client.search.side_effect = [
            RuntimeError("query extension unsupported"),
            SimpleNamespace(items=lambda: iter(items)),
        ]

        selected = self._search(client, max_items=2)

        self.assertEqual([item.id for item in selected], ["later-clear"])
        self.assertNotIn("max_items", client.search.call_args_list[1].kwargs)

    def test_fallback_scan_is_bounded(self):
        scanned = []

        def paginated_items():
            for index in range(250):
                scanned.append(index)
                yield self._item(f"cloudy-{index}", 80.0)

        client = mock.Mock()
        client.search.side_effect = [
            RuntimeError("query extension unsupported"),
            SimpleNamespace(items=paginated_items),
        ]

        selected = self._search(client, max_items=2)

        self.assertEqual(selected, [])
        self.assertEqual(len(scanned), 200)


if __name__ == "__main__":
    unittest.main()
