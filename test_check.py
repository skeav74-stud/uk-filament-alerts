import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "checker"))
from check import kilos, minimum_order, parse, annotate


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


if __name__ == "__main__":
    unittest.main()
