# Flight Agent — natural language in, booking page out

_By [SumThing Data](https://linktr.ee/sumthingdata) — “Your numbers, explained.”_

Talk to it like a person:

```bash
python3 flight_agent.py "Book me a flight from Newark to Chicago on
December 20, coming back December 27, for 2 people, business class"
```

It parses the trip, shows you what it understood, and builds a
**Google Flights link pre-filled with the trip**. Add `--open` and it
opens the booking page in your browser, where you review real fares and
complete the purchase.

## How it works

| Stage | What happens |
|---|---|
| **Parse** | Rule-based parser pulls out origin, destination, dates (handles "Dec 20", "2026-12-20", "tomorrow", "next Friday"), passengers, cabin, one-way vs round trip |
| **Resolve** | City names become airport codes (Newark → EWR, Chicago → ORD); a 40+ airport table in the code, easy to extend |
| **Confirm** | The parsed trip is printed back *before* any link opens — a misread date gets caught by a human, not by a wallet |
| **Navigate** | Builds a Google Flights deep link with route, dates, passengers, and cabin pre-filled |
| **Book** | The human books on the site itself — the agent never touches payment |

## Try it

```bash
python3 flight_agent.py "fly from newark to chicago on dec 20 returning dec 27"
python3 flight_agent.py "one way to los angeles tomorrow, 2 adults, business"
python3 flight_agent.py --open "EWR to ORD on 2026-12-20"
```

If something essential is missing (no destination, no date), it asks
instead of guessing — a wrong guess changes the price.

## Price watching

```bash
# Save a trip with the best price you've seen:
python3 flight_agent.py watch "from newark to chicago on dec 20 returning dec 27" --price 320

# Check every watched trip (run it daily — cron works well):
python3 flight_agent.py check
```

Each watch stores the best price seen. A check asks the price provider
for today's cheapest total; if it beats the stored price, you get a
**PRICE DROP** alert with the savings and the booking link, and the
stored price updates — so each drop alerts exactly once, and a price
rise never triggers a false alarm.

Live prices need a flight provider: set `DUFFEL_API_TOKEN` in the
environment (Duffel offers a free developer account). With no provider
configured, `check` says so plainly for each watch instead of guessing
a price.

## Android app

`android-app/` holds the mobile version — the same natural-language
booking flow on your phone, a price watchlist, and an **AR luggage
sizer** that measures your bag through the camera and checks it against
airline carry-on limits. See `android-app/README.md`.

## Growing it into a full agent

1. **LLM parser**: swap the rule parser for a model call (same pattern as
   the job agent's `explain`) so messier phrasing still parses — keep the
   rule-based check as a sanity pass on the model's output.
2. **Live fares**: connect a flight inventory API (e.g., Duffel or Amadeus)
   to compare total prices across airlines *before* choosing the booking
   page, instead of landing on a single search page.
3. **Traveler profile**: store home airport, seat and cabin preferences,
   and loyalty numbers so "book my usual trip to Chicago" just works.
4. **Watch mode**: re-check a booked or shortlisted trip daily for price
   drops and schedule changes.
5. **Guardrails**: never auto-purchase — booking is a human-confirmed step,
   and any fare quoted is the total (fare + taxes + fees) for the actual
   dates and passengers requested.
