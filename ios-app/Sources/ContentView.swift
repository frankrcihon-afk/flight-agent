import SwiftUI

struct Watch: Identifiable, Codable {
    var id = UUID()
    var label: String
    var baseline: Double
    var urlString: String
}

/// Flight Agent — iOS.
/// Describe a trip in plain English, get taken to a pre-filled booking
/// page, keep a price watchlist, and measure your bag with the
/// AR luggage sizer before you get to the airport.
struct ContentView: View {
    @State private var request = ""
    @State private var trip: FlightParser.Trip?
    @State private var priceText = ""
    @AppStorage("watches") private var watchesData: Data = Data()
    @State private var watches: [Watch] = []

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("e.g. from Newark to Chicago on Dec 20, back Dec 27, 2 people",
                              text: $request, axis: .vertical)
                        .lineLimit(2...4)
                    Button("Understand my trip") { trip = FlightParser.parse(request) }
                } header: { Text("✈️ Describe your trip") }

                if let trip {
                    Section {
                        Text(trip.summary)
                        if let url = FlightParser.bookingURL(trip),
                           trip.destination != nil, trip.depart != nil {
                            Link("Open the booking page", destination: url)
                                .font(.headline)
                        } else {
                            Text("Add a destination and a date and I'll build the booking link.")
                                .foregroundStyle(.secondary)
                        }
                        HStack {
                            TextField("Best price you saw ($)", text: $priceText)
                                .keyboardType(.decimalPad)
                            Button("Watch price") {
                                if let price = Double(priceText),
                                   let url = FlightParser.bookingURL(trip) {
                                    watches.append(Watch(label: trip.summary,
                                                         baseline: price,
                                                         urlString: url.absoluteString))
                                    saveWatches()
                                    priceText = ""
                                }
                            }
                        }
                    } header: { Text("Your trip") }
                }

                Section {
                    if watches.isEmpty {
                        Text("Nothing watched yet — add a trip with the price you saw, and check back for drops.")
                            .foregroundStyle(.secondary)
                    }
                    ForEach(watches) { w in
                        VStack(alignment: .leading, spacing: 3) {
                            Text(w.label)
                            Text("Watching below $\(Int(w.baseline))")
                                .font(.caption).foregroundStyle(.secondary)
                            if let url = URL(string: w.urlString) {
                                Link("Check live fares / book", destination: url).font(.caption)
                            }
                        }
                    }
                    .onDelete { idx in
                        watches.remove(atOffsets: idx)
                        saveWatches()
                    }
                } header: { Text("Price watchlist") }

                Section {
                    NavigationLink {
                        LuggageSizerView()
                    } label: {
                        Label("AR Luggage Sizer — will my bag fit?", systemImage: "suitcase.rolling")
                    }
                }
            }
            .navigationTitle("Flight Agent")
            .onAppear(perform: loadWatches)
        }
    }

    private func loadWatches() {
        if let decoded = try? JSONDecoder().decode([Watch].self, from: watchesData) {
            watches = decoded
        }
    }

    private func saveWatches() {
        if let encoded = try? JSONEncoder().encode(watches) {
            watchesData = encoded
        }
    }
}
