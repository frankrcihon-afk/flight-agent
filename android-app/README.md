# Flight Agent — Android app

The mobile twin of the Python flight agent, plus an AR luggage sizer.
Open this folder in **Android Studio**, let Gradle sync, and run it on a
phone (the AR sizer needs an ARCore-supported device).

## What it does

**Flight Agent (main screen)**
- Type a trip in plain English — *"from Newark to Chicago on Dec 20,
  back Dec 27, 2 people, business"* — the same parser as the Python
  version (Kotlin port in `FlightParser.kt`) reads it back to you.
- **Open the booking page**: launches Google Flights pre-filled with the
  trip; you review real fares and book there.
- **Price watchlist**: save a trip with the best price you've seen;
  watches live on-device, one tap back to the booking page.

**🧳 AR Luggage Sizer**
- Point the camera at your bag and tap its corners in AR: two taps for
  length, two for width, two for height.
- Distances come from the AR anchors' real-world positions (ARCore via
  SceneView), converted to inches and compared — largest side to largest
  limit — against airline carry-on sizes (United/American/Delta,
  Southwest, Spirit/Frontier personal item, JetBlue).
- Verdict on screen: ✅ fits, or ❌ too big, before you're at the gate
  paying a surprise fee.

## Layout

```
app/src/main/java/com/frankcihon/flightagent/
  MainActivity.kt        Compose UI: request, booking link, watchlist
  FlightParser.kt        natural-language trip parser + booking URL
  LuggageSizerActivity.kt  AR measuring + airline limit check
```

## Notes

- AR tracking drift of ~1 cm is normal; a measurement within half an
  inch of the limit is "too close to call" — the app says so in its
  own instructions.
- Live fare *checking* (automatic price-drop alerts) lives in the Python
  version (`flight_agent.py check`, Duffel provider); the app keeps the
  watchlist and deep-links you to live fares.
