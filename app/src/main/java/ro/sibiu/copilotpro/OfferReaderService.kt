package ro.sibiu.copilotpro

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import java.util.Locale

class OfferReaderService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastOfferKey: String = ""
    private var lastEmitTime: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            packageNames = arrayOf(
                "me.rider.android",
                "com.ubercab.driver"
            )
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 350L
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = (event?.packageName?.toString() ?: root.packageName?.toString() ?: "").lowercase(Locale.ROOT)
        if (pkg.isBlank()) return

        val platform = when {
            pkg.contains("bolt") || pkg.contains("rider") -> "Bolt"
            pkg.contains("uber") -> "Uber"
            else -> return
        }

        val texts = mutableListOf<String>()
        collectTexts(root, texts)
        if (texts.isEmpty()) return

        val joined = texts.joinToString(" | ")
        val lower = joined.lowercase(Locale.ROOT)

        val hasPrice = Regex("""\b\d{1,3}([.,]\d{1,2})?\s*(lei|ron)\b""").containsMatchIn(lower)
        val hasDistance = Regex("""\b\d{1,3}([.,]\d{1,2})?\s*km\b""").containsMatchIn(lower)
        val hasDuration = Regex("""\b\d{1,3}\s*(min|minute|mins)\b""").containsMatchIn(lower)

        if (!hasPrice || (!hasDistance && !hasDuration)) return

        val fare = extractFare(lower)
        val pickupKm = extractPickupKm(lower)
        val distanceKm = extractDistanceKm(lower)
        val durationMin = extractDurationMin(lower)

        if (fare <= 0.0 && distanceKm <= 0.0) return

        val offerKey = "$platform|$fare|$pickupKm|$distanceKm|$durationMin"
        val now = System.currentTimeMillis()
        if (offerKey == lastOfferKey && (now - lastEmitTime) < 5000L) {
            return
        }

        lastOfferKey = offerKey
        lastEmitTime = now

        val obj = JSONObject().apply {
            put("platform", platform)
            put("fare", fare)
            put("pickupKm", pickupKm)
            put("distanceKm", distanceKm)
            put("durationMin", durationMin)
            put("rawText", joined.take(400))
        }

        handler.post {
            MainActivity.onNativeOfferReceived(applicationContext, obj.toString())
        }
    }

    override fun onInterrupt() {
        // Nimic de curățat
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrEmpty() && txt.length < 180) {
            out.add(txt)
        }
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty() && desc.length < 180 && desc != txt) {
            out.add(desc)
        }
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), out)
        }
    }

    private fun extractFare(text: String): Double {
        val match = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*(?:lei|ron)""").find(text) ?: return 0.0
        return match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0
    }

    private fun extractPickupKm(text: String): Double {
        val match = Regex("""(?:preluare|pickup|la)\D{0,15}(\d{1,2}(?:[.,]\d{1,2})?)\s*km""").find(text)
            ?: return 0.0
        return match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0
    }

    private fun extractDistanceKm(text: String): Double {
        val allKm = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*km""").findAll(text)
            .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
            .toList()
        if (allKm.isEmpty()) return 0.0
        return if (allKm.size >= 2) allKm.last() else allKm.first()
    }

    private fun extractDurationMin(text: String): Int {
        val match = Regex("""(\d{1,3})\s*(?:min|minute|mins)""").find(text) ?: return 0
        return match.groupValues[1].toIntOrNull() ?: 0
    }
}
