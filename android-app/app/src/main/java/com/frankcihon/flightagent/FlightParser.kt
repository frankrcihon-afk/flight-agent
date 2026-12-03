package com.frankcihon.flightagent

import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Natural-language flight request parser — the Kotlin twin of flight_agent.py.
 * "from Newark to Chicago on Dec 20 returning Dec 27, 2 people, business"
 * becomes a structured trip plus a pre-filled Google Flights booking link.
 */
object FlightParser {

    private val airports = mapOf(
        "newark" to "EWR", "new york" to "JFK", "nyc" to "JFK", "jfk" to "JFK",
        "la guardia" to "LGA", "chicago" to "ORD", "o'hare" to "ORD", "midway" to "MDW",
        "los angeles" to "LAX", "lax" to "LAX", "san francisco" to "SFO", "boston" to "BOS",
        "washington" to "DCA", "dulles" to "IAD", "atlanta" to "ATL", "dallas" to "DFW",
        "houston" to "IAH", "denver" to "DEN", "seattle" to "SEA", "miami" to "MIA",
        "orlando" to "MCO", "las vegas" to "LAS", "phoenix" to "PHX",
        "philadelphia" to "PHL", "charlotte" to "CLT", "minneapolis" to "MSP",
        "detroit" to "DTW", "san diego" to "SAN", "austin" to "AUS",
        "london" to "LHR", "paris" to "CDG", "toronto" to "YYZ"
    )

    private val months = listOf(
        "january", "february", "march", "april", "may", "june", "july",
        "august", "september", "october", "november", "december"
    )

    const val HOME_AIRPORT = "EWR"

    data class Trip(
        val origin: String, val destination: String?,
        val depart: LocalDate?, val ret: LocalDate?,
        val passengers: Int, val cabin: String, val oneWay: Boolean
    )

    private fun firstAirportIn(segment: String): String? {
        var best: String? = null
        var bestPos = Int.MAX_VALUE
        for ((name, code) in airports) {
            val pos = segment.indexOf(name)
            if (pos in 0 until bestPos) { best = code; bestPos = pos }
        }
        if (best == null) {
            val m = Regex("\\b([A-Z]{3})\\b").find(segment)
            if (m != null) best = m.groupValues[1]
        }
        return best
    }

    private fun afterKeyword(text: String, keyword: String): String? {
        val idx = text.indexOf(keyword)
        return if (idx == -1) null else firstAirportIn(text.substring(idx + keyword.length))
    }

    private fun smartDate(month: Int, day: Int, year: Int?): LocalDate {
        val today = LocalDate.now()
        if (year != null) return LocalDate.of(year, month, day)
        val candidate = LocalDate.of(today.year, month, day)
        return if (candidate >= today) candidate else candidate.plusYears(1)
    }

    private fun parseDates(text: String): List<LocalDate> {
        val found = sortedSetOf<LocalDate>()
        Regex("(20\\d{2})-(\\d{1,2})-(\\d{1,2})").findAll(text).forEach {
            found += LocalDate.of(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        val monthAlt = (months + months.map { it.take(3) }).distinct().joinToString("|")
        Regex("($monthAlt)\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(20\\d{2}))?")
            .findAll(text).forEach { m ->
                val name = m.groupValues[1]
                val month = months.indexOfFirst { it == name || it.take(3) == name } + 1
                val year = m.groupValues[3].toIntOrNull()
                found += smartDate(month, m.groupValues[2].toInt(), year)
            }
        if ("tomorrow" in text) found += LocalDate.now().plusDays(1)
        if (Regex("\\btoday\\b").containsMatchIn(text)) found += LocalDate.now()
        return found.toList()
    }

    fun parse(text: String): Trip {
        val t = " " + text.lowercase() + " "
        val dates = parseDates(t)
        val oneWay = "one way" in t || "one-way" in t
        var pax = 1
        Regex("(\\d+)\\s*(people|persons|passengers|adults|travelers|travellers)")
            .find(t)?.let { pax = it.groupValues[1].toInt() }
        val cabin = listOf("premium economy", "business", "first", "economy")
            .firstOrNull { it in t } ?: "economy"
        var origin = afterKeyword(t, " from ")
        var destination = afterKeyword(t, " to ")
        if (destination == null && origin == null) destination = firstAirportIn(t)
        if (origin == null) origin = HOME_AIRPORT
        return Trip(
            origin = origin, destination = destination,
            depart = dates.getOrNull(0),
            ret = if (oneWay) null else dates.getOrNull(1),
            passengers = pax, cabin = cabin, oneWay = oneWay
        )
    }

    fun bookingUrl(trip: Trip): String {
        val fmt = DateTimeFormatter.ISO_LOCAL_DATE
        val q = StringBuilder("Flights from ${trip.origin} to ${trip.destination} on ${trip.depart?.format(fmt)}")
        if (trip.ret != null) q.append(" returning ${trip.ret.format(fmt)}")
        if (trip.oneWay) q.append(" one way")
        if (trip.passengers > 1) q.append(" for ${trip.passengers} passengers")
        if (trip.cabin != "economy") q.append(" ${trip.cabin} class")
        return "https://www.google.com/travel/flights?q=" + URLEncoder.encode(q.toString(), "UTF-8")
    }
}
