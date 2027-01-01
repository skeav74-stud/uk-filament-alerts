"""Collect UK PLA prices from shops' public Shopify product feeds into data/deals.json."""
import json, re, statistics, sys, time, urllib.request
from datetime import datetime, timezone
from pathlib import Path

SHOPS = {
    "Sunlu UK": "https://uk.store.sunlu.com",
    "Eryone UK": "https://uk.eryone3d.com",
    "Elegoo UK": "https://uk.elegoo.com",
    "Anycubic UK": "https://uk.anycubic.com",
}
DATA = Path(__file__).resolve().parent.parent / "data"
HISTORY_DAYS = 30


def kilos(text):
    """Total weight of a listing, or None if the text does not say."""
    t = text.lower()
    m = re.search(r"(\d+(?:\.\d+)?)\s*(kg|g)\b(?:\s*[x*×]\s*(\d+))?", t)
    if not m:
        return None
    weight = float(m[1]) / (1000 if m[2] == "g" else 1)
    count = int(m[3]) if m[3] else 1
    if not m[3]:
        # "4 x 1kg" or "4*1kg"; "MOQ: 5 rolls" is a minimum order, not a pack.
        before = re.search(r"(\d+)\s*[x*×]\s*$", t[: m.start()])
        count = int(before[1]) if before else 1
    total = weight * count
    return total if 0.2 <= total <= 50 else None


def minimum_order(title, handle="", body=""):
    """Rolls you must buy. 0 means a bundle listing that does not say how many."""
    for text in (title, handle, re.sub(r"<[^>]+>|&nbsp;", " ", body)):
        m = re.search(r"(?:moq|minimum order(?: quantity)?)(?:\s*(?:is|of))?\s*[:：\-]?\s*(\d+)", text.lower())
        if m:
            return int(m[1])
    return 0 if "bundle sale" in title.lower() else 1


def free_offer(*texts):
    """The wording of a buy-some-get-some-free offer, if the listing mentions one."""
    text = re.sub(r"<[^>]+>|&nbsp;", " ", " ".join(texts))
    m = re.search(r"bogof|buy\s*(?:\d+|one|two|three)\s*\+?\s*,?\s*get\s*(?:\d+|one|two)\s*(?:\w+\s*)?free", text, re.I)
    return m[0] if m else ""


def parse(shop, base, products):
    for p in products:
        title = p.get("title", "")
        if "pla" not in title.lower() or re.search(r"resin|printer|dryer|nozzle", title.lower()):
            continue
        for v in p.get("variants", []):
            name = f"{title} - {v.get('title', '')}"
            kg = kilos(v.get("title", "")) or kilos(title)
            price = float(v.get("price") or 0)
            if not kg or price <= 0:
                continue
            was = float(v.get("compare_at_price") or 0)
            yield {
                "id": f"{shop}:{v['id']}",
                "shop": shop,
                "name": name,
                "url": f"{base}/products/{p['handle']}?variant={v['id']}",
                "price": price,
                "kg": kg,
                "per_kg": round(price / kg, 2),
                "min_order": minimum_order(title, p.get("handle", ""), p.get("body_html") or ""),
                "offer": free_offer(title, v.get("title", ""), str(p.get("tags", "")), p.get("body_html") or ""),
                "in_stock": bool(v.get("available")),
                "on_sale": was > price,
            }


def annotate(items, history, today):
    """Flag likely pricing errors against each item's own recent median."""
    for item in items:
        days = history.setdefault(item["id"], {})
        earlier = [price for day, price in days.items() if day != today]
        usual = statistics.median(earlier) if len(earlier) >= 3 else None
        item["usual_per_kg"] = usual
        item["possible_error"] = bool(usual and item["per_kg"] <= usual * 0.5)
        days[today] = item["per_kg"]
        for day in sorted(days)[:-HISTORY_DAYS]:
            del days[day]
    return items


def warnings(items, old, now):
    """Warnings that work from day one: sudden drops and prices far below the market."""
    before = {i["id"]: i for i in old}
    market = statistics.median(i["per_kg"] for i in items) if items else 0
    for item in items:
        if item.get("stale"):
            continue
        last = before.get(item["id"], {})
        start, since = last.get("drop_from"), last.get("drop_since")
        recent = since and (now - datetime.fromisoformat(since)).total_seconds() < 86400
        if not (recent and item["per_kg"] <= start * 0.7):
            start, since = None, None
            if last.get("per_kg") and item["per_kg"] <= last["per_kg"] * 0.7:
                start, since = last["per_kg"], now.isoformat()
        item["drop_from"], item["drop_since"] = start, since
        if item["per_kg"] <= market * 0.5:
            item["possible_error"] = True
    return items


def fetch(base):
    products = []
    for page in range(1, 21):
        req = urllib.request.Request(
            f"{base}/products.json?limit=250&page={page}",
            headers={"User-Agent": "uk-filament-alerts (personal price checker)"},
        )
        with urllib.request.urlopen(req, timeout=30) as r:
            batch = json.load(r)["products"]
        products += batch
        if len(batch) < 250:
            break
        time.sleep(2)
    return products


def load(name, default):
    path = DATA / name
    return json.loads(path.read_text()) if path.exists() else default


def main():
    now = datetime.now(timezone.utc)
    old = load("deals.json", {"items": []})["items"]
    history = load("history.json", {})
    items, errors = [], {}
    for shop, base in SHOPS.items():
        try:
            found = list(parse(shop, base, fetch(base)))
            if not found:
                raise ValueError("no PLA listings found")
            items += annotate(found, history, now.date().isoformat())
        except Exception as e:  # one broken shop must not stop the others
            errors[shop] = str(e)
            items += [{**i, "stale": True} for i in old if i["shop"] == shop]
        print(shop, errors.get(shop, "ok"))
    warnings(items, old, now)
    items.sort(key=lambda i: i["per_kg"])
    DATA.mkdir(exist_ok=True)
    (DATA / "deals.json").write_text(json.dumps(
        {"checked": now.isoformat(timespec="minutes"), "errors": errors, "items": items}, indent=1))
    (DATA / "history.json").write_text(json.dumps(history))
    if len(errors) == len(SHOPS):
        sys.exit("Every shop failed")


if __name__ == "__main__":
    main()
