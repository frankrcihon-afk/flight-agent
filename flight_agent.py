#!/usr/bin/env python3
"""
Flight Agent — talk to it in plain English, it takes you to a booking page.

  "Book me a flight from Newark to Chicago on December 20,
   coming back December 27, for 2 people, business class"

The agent:
  1. PARSES the request — origin, destination, dates, passengers, cabin
     (rule-based parser below; an LLM parser can replace it — same pattern
     as the job agent: model for understanding, rules for the final check)
  2. RESOLVES cities to airport codes (EWR, ORD, ...)
  3. BUILDS a booking-page link (Google Flights search, pre-filled with the
     trip) and OPENS it in the browser — the human reviews real fares and
     completes the purchase on the booking site itself

Design rules (borrowed from real booking workflows):
  - Never guess a missing detail that changes the price — ask instead.
  - Show the parsed trip back before opening the page, so a misread date
    or city gets caught by the human, not by their wallet.
  - The agent searches and navigates; payment always happens with the
    human on the booking site.

Usage:
  python3 flight_agent.py "fly from newark to chicago on dec 20 returning dec 27"
  python3 flight_agent.py --open "one way to los angeles tomorrow, 2 adults, business"
"""

import json
import os
import re
import sys
import urllib.parse
import urllib.request
import webbrowser
from datetime import date, timedelta
from pathlib import Path

HERE = Path(__file__).parent
WATCHLIST = HERE / "watchlist.json"

# ---------------------------------------------------------------- airports
# City / airport name -> IATA code. Extend freely.
AIRPORTS = {
    "newark": "EWR", "new york": "JFK", "nyc": "JFK", "jfk": "JFK",
    "la guardia": "LGA", "laguardia": "LGA",
    "chicago": "ORD", "o'hare": "ORD", "ohare": "ORD", "midway": "MDW",
    "los angeles": "LAX", "lax": "LAX", "san francisco": "SFO",
    "boston": "BOS", "washington": "DCA", "dc": "DCA", "dulles": "IAD",
    "atlanta": "ATL", "dallas": "DFW", "houston": "IAH", "denver": "DEN",
    "seattle": "SEA", "miami": "MIA", "orlando": "MCO", "las vegas": "LAS",
    "phoenix": "PHX", "philadelphia": "PHL", "charlotte": "CLT",
    "minneapolis": "MSP", "detroit": "DTW", "salt lake city": "SLC",
    "san diego": "SAN", "austin": "AUS", "nashville": "BNA",
    "london": "LHR", "paris": "CDG", "toronto": "YYZ",
}

MONTHS = {m: i + 1 for i, m in enumerate(
    ["january", "february", "march", "april", "may", "june", "july",
     "august", "september", "october", "november", "december"])}
for _full, _num in list(MONTHS.items()):
    MONTHS[_full[:3]] = _num
WEEKDAYS = {d: i for i, d in enumerate(
    ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"])}

CABINS = ["economy", "premium economy", "business", "first"]


def _smart_date(month: int, day: int, year: int | None) -> date:
    """A date with no year means its next occurrence (this year if still ahead)."""
    today = date.today()
    if year:
        return date(year, month, day)
    candidate = date(today.year, month, day)
    return candidate if candidate >= today else date(today.year + 1, month, day)


def _parse_dates(text: str) -> list[date]:
    found = []
    # ISO dates: 2026-12-20
    for y, m, d in re.findall(r"(20\d{2})-(\d{1,2})-(\d{1,2})", text):
        found.append(date(int(y), int(m), int(d)))
    # "december 20" / "dec 20, 2026"
    for name, d, y in re.findall(
            r"(january|february|march|april|may|june|july|august|september|"
            r"october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|oct|"
            r"nov|dec)\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(20\d{2}))?", text):
        found.append(_smart_date(MONTHS[name], int(d), int(y) if y else None))
    # relative: tomorrow / today
    if "tomorrow" in text:
        found.append(date.today() + timedelta(days=1))
    if re.search(r"\btoday\b", text):
        found.append(date.today())
    # "next friday"
    for name in re.findall(r"next\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)", text):
        delta = (WEEKDAYS[name] - date.today().weekday()) % 7 or 7
        found.append(date.today() + timedelta(days=delta))
    return sorted(set(found))


HOME_AIRPORT = "EWR"  # used when a request names no origin ("flight to Miami")


def _first_airport_in(segment: str) -> str | None:
    best, best_pos = None, len(segment) + 1
    for name, code in AIRPORTS.items():
        pos = segment.find(name)
        if pos != -1 and pos < best_pos:
            best, best_pos = code, pos
    if best is None:  # bare 3-letter code, e.g. "EWR to ORD"
        m = re.search(r"\b([A-Z]{3})\b", segment)
        if m:
            best = m.group(1)
    return best


def _find_airport(text: str, after: str) -> str | None:
    """Find the first airport mentioned after a keyword like 'from' / 'to'.
    Returns None when the keyword isn't there — never guesses from the
    whole sentence (that once turned 'to Los Angeles' into LAX -> LAX)."""
    idx = text.find(after)
    if idx == -1:
        return None
    return _first_airport_in(text[idx + len(after):])


def parse_request(text: str) -> dict:
    t = " " + text.lower() + " "
    dates = _parse_dates(t)
    one_way = "one way" in t or "one-way" in t
    pax = 1
    m = re.search(r"(\d+)\s*(?:people|persons|passengers|adults|travelers|travellers)", t)
    if m:
        pax = int(m.group(1))
    elif "two" in t and ("people" in t or "adults" in t):
        pax = 2
    cabin = next((c for c in CABINS if c in t), "economy")
    origin = _find_airport(t, " from ")
    destination = _find_airport(t, " to ")
    if destination is None and origin is None:
        # "flight to miami" style: a single airport named is the destination
        destination = _first_airport_in(t)
    if origin is None:
        origin = HOME_AIRPORT  # stated in the confirm-back, never silent
    trip = {
        "origin": origin,
        "destination": destination,
        "depart": dates[0] if dates else None,
        "return": dates[1] if len(dates) > 1 and not one_way else None,
        "passengers": pax,
        "cabin": cabin,
        "one_way": one_way,
    }
    return trip


def booking_url(trip: dict) -> str:
    """Google Flights deep link with the trip pre-filled."""
    q = f"Flights from {trip['origin']} to {trip['destination']} on {trip['depart']}"
    if trip["return"]:
        q += f" returning {trip['return']}"
    if trip["one_way"]:
        q += " one way"
    if trip["passengers"] > 1:
        q += f" for {trip['passengers']} passengers"
    if trip["cabin"] != "economy":
        q += f" {trip['cabin']} class"
    return "https://www.google.com/travel/flights?q=" + urllib.parse.quote(q)


# ---------------------------------------------------------------- price watch
# The agent keeps a watchlist of trips with the best price seen so far.
# `check` asks the price provider for today's cheapest total; when it beats
# the stored price, the user gets an alert with the booking link, and the
# stored price drops to the new low (so each drop alerts exactly once).

def _load_watches() -> list:
    if WATCHLIST.exists():
        return json.loads(WATCHLIST.read_text())
    return []


def _save_watches(watches: list):
    WATCHLIST.write_text(json.dumps(watches, indent=1))


def get_current_price(trip: dict) -> float | None:
    """
    Cheapest total price for the trip from a live flight provider.
    Uses Duffel when DUFFEL_API_TOKEN is set in the environment; returns
    None when no provider is configured (the checker then says so plainly
    instead of inventing a price).
    """
    token = os.environ.get("DUFFEL_API_TOKEN")
    if not token:
        return None
    slices = [{"origin": trip["origin"], "destination": trip["destination"],
               "departure_date": str(trip["depart"])}]
    if trip.get("return"):
        slices.append({"origin": trip["destination"], "destination": trip["origin"],
                       "departure_date": str(trip["return"])})
    body = json.dumps({"data": {
        "slices": slices,
        "passengers": [{"type": "adult"}] * trip.get("passengers", 1),
        "cabin_class": trip.get("cabin", "economy").replace("premium ", "premium_"),
    }}).encode()
    req = urllib.request.Request(
        "https://api.duffel.com/air/offer_requests?return_offers=true",
        data=body, method="POST",
        headers={"Authorization": f"Bearer {token}",
                 "Duffel-Version": "v2", "Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        offers = json.loads(resp.read())["data"]["offers"]
    if not offers:
        return None
    return min(float(o["total_amount"]) for o in offers)


def add_watch(text: str, baseline_price: float):
    trip = parse_request(text)
    if not trip["destination"] or not trip["depart"]:
        print("A watch needs a destination and a departure date.")
        return
    watches = _load_watches()
    entry = {**trip, "depart": str(trip["depart"]),
             "return": str(trip["return"]) if trip["return"] else None,
             "best_price": baseline_price}
    watches.append(entry)
    _save_watches(watches)
    print(f"Watching {entry['origin']} -> {entry['destination']} on {entry['depart']}"
          f" — baseline ${baseline_price:.0f}. I'll flag any drop below that.")


def check_watches(price_fn=None):
    """Compare every watched trip against today's price; alert on drops."""
    price_fn = price_fn or get_current_price
    watches = _load_watches()
    if not watches:
        print("No trips on the watchlist yet.")
        return
    alerts = 0
    for w in watches:
        trip = {**w, "depart": date.fromisoformat(w["depart"]),
                "return": date.fromisoformat(w["return"]) if w["return"] else None}
        current = price_fn(trip)
        label = f"{w['origin']} -> {w['destination']} on {w['depart']}"
        if current is None:
            print(f"{label}: no price provider configured "
                  f"(set DUFFEL_API_TOKEN) — cannot check today.")
            continue
        if current < w["best_price"]:
            drop = w["best_price"] - current
            print(f"PRICE DROP: {label} was ${w['best_price']:.0f}, "
                  f"now ${current:.0f} (save ${drop:.0f})")
            print(f"  Book it: {booking_url(trip)}")
            w["best_price"] = current
            alerts += 1
        else:
            print(f"{label}: ${current:.0f} — no drop (best seen ${w['best_price']:.0f}).")
    _save_watches(watches)
    return alerts


def main():
    args = sys.argv[1:]
    if args and args[0] == "watch":
        # watch "<trip in plain english>" --price 320
        price = None
        if "--price" in args:
            i = args.index("--price")
            price = float(args[i + 1])
            args = args[:i] + args[i + 2:]
        if price is None:
            print('A watch needs the price you saw:  watch "..." --price 320')
            return
        add_watch(" ".join(args[1:]), price)
        return
    if args and args[0] == "check":
        check_watches()
        return
    open_page = "--open" in args
    text = " ".join(a for a in args if a != "--open")
    if not text:
        print(__doc__)
        return
    trip = parse_request(text)
    missing = [k for k in ("origin", "destination", "depart") if not trip[k]]
    print("I understood:")
    print(f"  {trip['origin'] or '?'} -> {trip['destination'] or '?'}"
          f"  depart {trip['depart'] or '?'}"
          + (f"  return {trip['return']}" if trip["return"] else "  (one way)" if trip["one_way"] else "")
          + f"  | {trip['passengers']} passenger(s), {trip['cabin']}")
    if missing:
        print(f"Missing: {', '.join(missing)} — tell me and I'll build the link.")
        return
    url = booking_url(trip)
    print("Booking page:", url)
    if open_page:
        webbrowser.open(url)
        print("Opened in your browser — review the fares and book there.")


if __name__ == "__main__":
    main()
