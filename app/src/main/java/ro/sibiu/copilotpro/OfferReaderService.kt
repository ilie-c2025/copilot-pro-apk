package ro.sibiu.copilotpro

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

class OfferReaderService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastEmitTime: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = event?.packageName?.toString() ?: root.packageName?.toString() ?: return
        if (pkg != "com.ubercab.driver" && pkg != "ee.mtakso.driver") return

        val texts = mutableListOf<String>()
        collectTexts(root, texts)
        if (texts.isEmpty()) return

        val joined = texts.joinToString(" | ")
        val now = System.currentTimeMillis()
        if (joined == lastSignature && now - lastEmitTime < 2500L) return

        val hasPrice = Regex("""\b\d{1,3}([.,]\d{1,2})?\s*(lei|ron)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(joined)
        val hasDistance = Regex("""\b\d{1,3}([.,]\d{1,2})?\s*km\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(joined)

        if (!hasPrice && !hasDistance) return

        lastSignature = joined
        lastEmitTime = now

        val platform = if (pkg.contains("mtakso", ignoreCase = true)) "Bolt" else "Uber"
        val fareMatch = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*(?:lei|ron)""", RegexOption.IGNORE_CASE)
            .find(joined)
        val fare = fareMatch?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull() ?: 0.0

        val kmMatches = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*km""", RegexOption.IGNORE_CASE)
            .findAll(joined)
            .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
            .toList()

        val pickupKm = if (kmMatches.size >= 2) kmMatches.first() else 0.5
        val distanceKm = if (kmMatches.size >= 2) kmMatches.last() else (kmMatches.firstOrNull() ?: 1.0)

        val minMatch = Regex("""(\d{1,3})\s*min""", RegexOption.IGNORE_CASE).find(joined)
        val durationMin = minMatch?.groupValues?.get(1)?.toIntOrNull() ?: 10

        val payload = JSONObject().apply {
            put("platform", platform)
            put("fare", fare)
            put("distanceKm", distanceKm)
            put("pickupKm", pickupKm)
            put("durationMin", durationMin)
            put("pickup", texts.firstOrNull() ?: "Preluare detectată")
            put("dropoff", texts.getOrElse(1) { texts.lastOrNull() ?: "Destinație detectată" })
            put("payment", if (joined.contains("cash", ignoreCase = true) || joined.contains("numerar", ignoreCase = true)) "Cash" else "Card")
            put("source", "NATIV")
        }.toString()

        MainActivity.sendOfferToWeb(payload)
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrEmpty() && txt.length in 2..120) {
            out.add(txt)
        }
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), out)
        }
    }

    override fun onInterrupt() {}
}
