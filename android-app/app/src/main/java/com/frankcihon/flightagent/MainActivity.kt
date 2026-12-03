package com.frankcihon.flightagent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Flight Agent — Android.
 *
 * Type a trip in plain English, get taken to a pre-filled booking page.
 * Save trips to the price watchlist (baseline price stored on-device;
 * the Python version's `check` command compares live fares against it).
 * Plus the AR luggage sizer: measure a bag with your camera and check it
 * against airline carry-on limits before you get to the airport.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FlightAgentApp(this) }
    }
}

data class Watch(val label: String, val baseline: Double, val url: String)

@Composable
fun FlightAgentApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("watches", Context.MODE_PRIVATE) }
    var request by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<FlightParser.Trip?>(null) }
    var priceText by remember { mutableStateOf("") }
    var watches by remember {
        mutableStateOf(
            (prefs.getStringSet("items", emptySet()) ?: emptySet()).mapNotNull { s ->
                val p = s.split("|")
                if (p.size == 3) Watch(p[0], p[1].toDouble(), p[2]) else null
            }
        )
    }

    fun saveWatches() {
        prefs.edit().putStringSet("items",
            watches.map { "${it.label}|${it.baseline}|${it.url}" }.toSet()).apply()
    }

    MaterialTheme {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("✈️ Flight Agent", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text("Describe your trip in plain English — I'll take you to the booking page.",
                style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = request, onValueChange = { request = it },
                label = { Text("e.g. from Newark to Chicago on Dec 20, back Dec 27, 2 people") },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = { parsed = FlightParser.parse(request) },
                modifier = Modifier.fillMaxWidth()) { Text("Understand my trip") }

            parsed?.let { trip ->
                Spacer(Modifier.height(12.dp))
                val summary = "${trip.origin} → ${trip.destination ?: "?"} · depart ${trip.depart ?: "?"} " +
                    (trip.ret?.let { "· return $it " } ?: if (trip.oneWay) "· one way " else "") +
                    "· ${trip.passengers} passenger(s), ${trip.cabin}"
                Text(summary, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse(FlightParser.bookingUrl(trip))))
                }, modifier = Modifier.fillMaxWidth()) { Text("Open the booking page") }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = priceText, onValueChange = { priceText = it },
                        label = { Text("Best price you saw ($)") }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        priceText.toDoubleOrNull()?.let { price ->
                            watches = watches + Watch(summary, price, FlightParser.bookingUrl(trip))
                            saveWatches(); priceText = ""
                        }
                    }) { Text("Watch price") }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("Price watchlist", style = MaterialTheme.typography.titleMedium)
            if (watches.isEmpty())
                Text("Nothing watched yet — add a trip with the price you saw, and check back for drops.",
                    style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)) {
                items(watches) { w ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(w.label, style = MaterialTheme.typography.bodyMedium)
                            Text("Watching below $${w.baseline.toInt()}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(w.url)))
                        }) { Text("Book") }
                        TextButton(onClick = { watches = watches - w; saveWatches() }) { Text("Remove") }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = {
                context.startActivity(Intent(context, LuggageSizerActivity::class.java))
            }, modifier = Modifier.fillMaxWidth()) {
                Text("🧳 AR Luggage Sizer — will my bag fit?")
            }
        }
    }
}
