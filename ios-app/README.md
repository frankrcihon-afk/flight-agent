# Flight Agent — iOS app (SwiftUI)

The iPhone twin of the flight agent: SwiftUI + ARKit. It mirrors the
Android app feature for feature.

## Run it

1. Install [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`),
   run `xcodegen generate` in this folder — or create a new SwiftUI app
   in Xcode and drop the `Sources/` files in.
2. Open the project in **Xcode**, pick your iPhone (the AR sizer needs a
   real device with ARKit; the flight screens also work in the simulator).
3. Run.

## What it does

**Flight Agent (main screen)**
- Type a trip in plain English — *"from Newark to Chicago on Dec 20,
  back Dec 27, 2 people, business"* — `FlightParser.swift` (the same
  parser as the Python/Kotlin versions) reads it back to you.
- **Open the booking page**: launches Google Flights pre-filled with
  the trip; review real fares and book there.
- **Price watchlist**: save a trip with the best price you've seen;
  watches persist on-device, one tap back to live fares.

**🧳 AR Luggage Sizer**
- ARKit + RealityKit: tap your bag's corners in AR — two taps each for
  length, width, height — distances come from the raycast world
  positions, converted to inches.
- Checked largest-side-to-largest-limit against airline carry-on sizes
  (United/American/Delta, Southwest, Spirit/Frontier personal item,
  JetBlue), with a ✅ fits / ❌ too-big verdict.

## Layout

```
Sources/
  FlightAgentApp.swift    @main app entry
  ContentView.swift       request, booking link, watchlist
  FlightParser.swift      natural-language trip parser + booking URL
  LuggageSizerView.swift  ARKit measuring + airline limit check
project.yml               XcodeGen project spec
```

## Notes

- AR tracking drift of ~1 cm is normal; within half an inch of the
  limit is too close to call.
- Automatic price-drop *alerts* live in the Python version
  (`flight_agent.py check`, Duffel provider); the app keeps the
  watchlist and deep-links to live fares.
