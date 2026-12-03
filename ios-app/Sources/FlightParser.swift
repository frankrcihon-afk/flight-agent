import Foundation

/// Natural-language flight request parser — the Swift twin of flight_agent.py.
/// "from Newark to Chicago on Dec 20 returning Dec 27, 2 people, business"
/// becomes a structured trip plus a pre-filled Google Flights booking link.
enum FlightParser {

    struct Trip {
        var origin: String
        var destination: String?
        var depart: Date?
        var ret: Date?
        var passengers: Int
        var cabin: String
        var oneWay: Bool

        var summary: String {
            let f = DateFormatter()
            f.dateFormat = "MMM d, yyyy"
            var s = "\(origin) → \(destination ?? "?") · depart \(depart.map(f.string(from:)) ?? "?")"
            if let r = ret { s += " · return \(f.string(from: r))" }
            else if oneWay { s += " · one way" }
            s += " · \(passengers) passenger(s), \(cabin)"
            return s
        }
    }

    static let homeAirport = "EWR"

    private static let airports: [(String, String)] = [
        ("newark", "EWR"), ("new york", "JFK"), ("nyc", "JFK"), ("jfk", "JFK"),
        ("la guardia", "LGA"), ("chicago", "ORD"), ("o'hare", "ORD"), ("midway", "MDW"),
        ("los angeles", "LAX"), ("lax", "LAX"), ("san francisco", "SFO"), ("boston", "BOS"),
        ("washington", "DCA"), ("dulles", "IAD"), ("atlanta", "ATL"), ("dallas", "DFW"),
        ("houston", "IAH"), ("denver", "DEN"), ("seattle", "SEA"), ("miami", "MIA"),
        ("orlando", "MCO"), ("las vegas", "LAS"), ("phoenix", "PHX"),
        ("philadelphia", "PHL"), ("charlotte", "CLT"), ("minneapolis", "MSP"),
        ("detroit", "DTW"), ("san diego", "SAN"), ("austin", "AUS"),
        ("london", "LHR"), ("paris", "CDG"), ("toronto", "YYZ")
    ]

    private static let months = ["january", "february", "march", "april", "may", "june",
                                 "july", "august", "september", "october", "november", "december"]

    private static func firstAirport(in segment: String) -> String? {
        var best: String? = nil
        var bestPos = Int.max
        for (name, code) in airports {
            if let r = segment.range(of: name) {
                let pos = segment.distance(from: segment.startIndex, to: r.lowerBound)
                if pos < bestPos { best = code; bestPos = pos }
            }
        }
        if best == nil,
           let m = segment.range(of: #"\b[A-Z]{3}\b"#, options: .regularExpression) {
            best = String(segment[m])
        }
        return best
    }

    private static func afterKeyword(_ text: String, _ keyword: String) -> String? {
        guard let r = text.range(of: keyword) else { return nil }
        return firstAirport(in: String(text[r.upperBound...]))
    }

    private static func smartDate(month: Int, day: Int, year: Int?) -> Date? {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = .current
        var c = DateComponents()
        c.month = month; c.day = day
        if let y = year { c.year = y; return cal.date(from: c) }
        c.year = cal.component(.year, from: Date())
        guard let candidate = cal.date(from: c) else { return nil }
        if candidate >= Calendar.current.startOfDay(for: Date()) { return candidate }
        return cal.date(byAdding: .year, value: 1, to: candidate)
    }

    private static func parseDates(_ text: String) -> [Date] {
        var found = Set<Date>()
        let cal = Calendar(identifier: .gregorian)
        // ISO: 2026-12-20
        if let re = try? NSRegularExpression(pattern: #"(20\d{2})-(\d{1,2})-(\d{1,2})"#) {
            for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                func g(_ i: Int) -> Int { Int(text[Range(m.range(at: i), in: text)!])! }
                var c = DateComponents(); c.year = g(1); c.month = g(2); c.day = g(3)
                if let d = cal.date(from: c) { found.insert(d) }
            }
        }
        // "december 20" / "dec 20, 2026"
        let alt = (months + months.map { String($0.prefix(3)) }).joined(separator: "|")
        if let re = try? NSRegularExpression(pattern: "(\(alt))\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(20\\d{2}))?") {
            for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                let name = String(text[Range(m.range(at: 1), in: text)!])
                let month = months.firstIndex { $0 == name || String($0.prefix(3)) == name }! + 1
                let day = Int(text[Range(m.range(at: 2), in: text)!])!
                let year = m.range(at: 3).location != NSNotFound
                    ? Int(text[Range(m.range(at: 3), in: text)!]) : nil
                if let d = smartDate(month: month, day: day, year: year) { found.insert(d) }
            }
        }
        if text.contains("tomorrow") { found.insert(cal.date(byAdding: .day, value: 1, to: Date())!) }
        return found.sorted()
    }

    static func parse(_ raw: String) -> Trip {
        let t = " " + raw.lowercased() + " "
        let dates = parseDates(t)
        let oneWay = t.contains("one way") || t.contains("one-way")
        var pax = 1
        if let re = try? NSRegularExpression(pattern: #"(\d+)\s*(people|persons|passengers|adults|travelers|travellers)"#),
           let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) {
            pax = Int(t[Range(m.range(at: 1), in: t)!]) ?? 1
        }
        let cabin = ["premium economy", "business", "first", "economy"].first { t.contains($0) } ?? "economy"
        var origin = afterKeyword(t, " from ")
        var destination = afterKeyword(t, " to ")
        if destination == nil && origin == nil { destination = firstAirport(in: t) }
        if origin == nil { origin = homeAirport }
        return Trip(origin: origin!, destination: destination,
                    depart: dates.first,
                    ret: oneWay ? nil : (dates.count > 1 ? dates[1] : nil),
                    passengers: pax, cabin: cabin, oneWay: oneWay)
    }

    static func bookingURL(_ trip: Trip) -> URL? {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        var q = "Flights from \(trip.origin) to \(trip.destination ?? "") on \(trip.depart.map(f.string(from:)) ?? "")"
        if let r = trip.ret { q += " returning \(f.string(from: r))" }
        if trip.oneWay { q += " one way" }
        if trip.passengers > 1 { q += " for \(trip.passengers) passengers" }
        if trip.cabin != "economy" { q += " \(trip.cabin) class" }
        var comps = URLComponents(string: "https://www.google.com/travel/flights")
        comps?.queryItems = [URLQueryItem(name: "q", value: q)]
        return comps?.url
    }
}
