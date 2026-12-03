package com.frankcihon.flightagent

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.math.Position
import io.github.sceneview.node.SphereNode
import kotlin.math.sqrt

/**
 * AR Luggage Sizer.
 *
 * Point the camera at your bag, let ARCore find a surface, then tap the
 * bag's corners: tap two opposite corners for LENGTH, two for WIDTH, two
 * for HEIGHT (6 taps). Each pair's real-world distance is computed from
 * the AR anchors' world positions, then compared against the selected
 * airline's carry-on limits — green means it fits the overhead bin.
 *
 * Needs an ARCore-supported phone and good light. Measure on a flat
 * surface with the bag still; AR tracking drift of ~1 cm is normal, so
 * treat a result within half an inch of the limit as "too close to call".
 */
class LuggageSizerActivity : ComponentActivity() {

    data class AirlineLimit(val name: String, val l: Double, val w: Double, val h: Double) // inches

    companion object {
        val LIMITS = listOf(
            AirlineLimit("United / American / Delta (carry-on)", 22.0, 14.0, 9.0),
            AirlineLimit("Southwest (carry-on)", 24.0, 16.0, 10.0),
            AirlineLimit("Spirit / Frontier (personal item)", 18.0, 14.0, 8.0),
            AirlineLimit("JetBlue (carry-on)", 22.0, 14.0, 9.0)
        )
        val STEPS = listOf("LENGTH", "WIDTH", "HEIGHT")
    }

    private lateinit var sceneView: ARSceneView
    private lateinit var status: TextView
    private val points = mutableListOf<Position>()
    private val dimsCm = mutableMapOf<String, Double>()
    private var limit = LIMITS[0]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            textSize = 17f
            setPadding(36, 28, 36, 28)
            text = instructions()
        }
        sceneView = ARSceneView(this)
        sceneView.onTouchAr = { hitResult, _ ->
            val anchor = hitResult.createAnchor()
            val node = AnchorNode(sceneView.engine, anchor)
            node.addChildNode(
                SphereNode(sceneView.engine, radius = 0.008f)
            )
            sceneView.addChildNode(node)
            val p = anchor.pose
            points += Position(p.tx(), p.ty(), p.tz())
            onPointPlaced()
            true
        }

        val layout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(status)
            addView(sceneView, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(layout)
    }

    private fun instructions(): String {
        val next = STEPS.firstOrNull { it !in dimsCm } ?: return verdict()
        val tapsNeeded = 2 - (points.size % 2)
        return "🧳 AR Luggage Sizer — ${limit.name}\n" +
            "Tap both ends of the bag's $next ($tapsNeeded tap(s) to go). " +
            "Tap RESET by starting over if you mis-tap."
    }

    private fun onPointPlaced() {
        if (points.size % 2 == 0) {
            val a = points[points.size - 2]
            val b = points[points.size - 1]
            val distCm = distance(a, b) * 100.0
            val step = STEPS.first { it !in dimsCm }
            dimsCm[step] = distCm
        }
        status.text = if (dimsCm.size == 3) verdict() else instructions()
    }

    private fun distance(a: Position, b: Position): Double {
        val dx = (a.x - b.x).toDouble()
        val dy = (a.y - b.y).toDouble()
        val dz = (a.z - b.z).toDouble()
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun verdict(): String {
        val l = dimsCm["LENGTH"]!! / 2.54
        val w = dimsCm["WIDTH"]!! / 2.54
        val h = dimsCm["HEIGHT"]!! / 2.54
        val sorted = listOf(l, w, h).sortedDescending()
        val fits = sorted[0] <= limit.l && sorted[1] <= limit.w && sorted[2] <= limit.h
        return buildString {
            append("📏 Your bag: %.1f × %.1f × %.1f in\n".format(sorted[0], sorted[1], sorted[2]))
            append("Airline limit (${limit.name}): ${limit.l} × ${limit.w} × ${limit.h} in\n")
            append(if (fits) "✅ FITS as a carry-on." else "❌ TOO BIG for this airline's carry-on — check it or pick a smaller bag.")
        }
    }

    override fun onResume() { super.onResume(); sceneView.onResume(this) }
    override fun onPause() { super.onPause(); sceneView.onPause(this) }
    override fun onDestroy() { super.onDestroy(); sceneView.destroy() }
}
