import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "checker"))
from check import kilos, minimum_order, parse, annotate, free_offer, warnings
from datetime import datetime, timezone


class Tests(unittest.TestCase):
    def test_weights(self):
        self.assertEqual(kilos("PLA 1kg"), 1)
        self.assertEqual(kilos("PLA 250g*8 bundle"), 2)
        self.assertEqual(kilos("PLA 4 x 1kg"), 4)
        self.assertEqual(kilos("PLA 1kg (MOQ: 5 Rolls)"), 1)
        self.assertIsNone(kilos("PLA sample"))

    def test_moq(self):
        self.assertEqual(minimum_order("PLA 1kg (MOQ:10 Rolls,Mixable)"), 10)

    def test_parse_and_error_flag(self):
        products = [{"title": "PLA Filament 1KG", "handle": "pla", "variants": [
            {"id": 1, "title": "Black", "price": "4.00", "compare_at_price": "12.00", "available": True}]}]
        items = list(parse("Shop", "https://example.test", products))
        self.assertTrue(items[0]["on_sale"])
        history = {"Shop:1": {"2026-12-01": 10, "2026-12-02": 10, "2026-12-03": 11}}
        self.assertTrue(annotate(items, history, "2027-01-01")[0]["possible_error"])

    def test_bundle_minimum(self):
        self.assertEqual(minimum_order("(Bundle Sale) PLA", "pla-lite", "<p>MOQ is 10 rolls</p>"), 10)
        self.assertEqual(minimum_order("(Bundle Sale) PLA", "pla-lite"), 0)

    def test_free_offer(self):
        self.assertTrue(free_offer("PLA Buy 1 Get 1 Free"))
        self.assertTrue(free_offer("<b>Buy 10+, get 1 free</b>"))
        self.assertFalse(free_offer("Buy now, get free delivery"))

    def test_drop_and_market_warning(self):
        now = datetime(2027, 1, 1, tzinfo=timezone.utc)
        items = [{"id": "a", "per_kg": 5}, {"id": "b", "per_kg": 12}, {"id": "c", "per_kg": 13}]
        warnings(items, [{"id": "a", "per_kg": 12}], now)
        self.assertEqual(items[0]["drop_from"], 12)
        self.assertTrue(items[0]["possible_error"])
        self.assertIsNone(items[1]["drop_from"])


if __name__ == "__main__":
    unittest.main()
