package ro.sibiu.copilotpro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class FloatingOfferService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())
    private val removeRunnable = Runnable { removeOverlay() }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            return START_NOT_STICKY
        }

        val rawJson = intent?.getStringExtra("offer_json") ?: return START_NOT_STICKY
        val obj = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            JSONObject()
        }

        showInformativeCard(obj)
        return START_NOT_STICKY
    }

    private fun showInformativeCard(obj: JSONObject) {
        removeOverlay()
        handler.removeCallbacks(removeRunnable)

        val platform = obj.optString("platform", "Uber")
        val fare = obj.optDouble("fare", 0.0)
        val leiPerKm = obj.optDouble("leiPerKm", 0.0)
        val leiPerMin = obj.optDouble("leiPerMin", 0.0)
        val pickup = obj.optString("pickup", "-")
        val dropoff = obj.optString("dropoff", "-")
        val verdict = obj.optString("verdict", "INFO")
        val zoneAlert = obj.optBoolean("zoneAlert", false)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
            setBackgroundColor(
                if (zoneAlert) Color.parseColor("#7F1D1D")
                else Color.parseColor("#E6151A23")
            )
        }

        val titleTv = TextView(this).apply {
            text = "$platform • ${String.format("%.2f", fare)} RON ($verdict)"
            setTextColor(Color.WHITE)
            textSize = 16f
        }

        val routeTv = TextView(this).apply {
            text = "Preluare: $pickup\nDestinație: $dropoff"
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 13f
        }

        val metricsTv = TextView(this).apply {
            text = "${String.format("%.2f", leiPerKm)} LEI/km • ${String.format("%.2f", leiPerMin)} LEI/min"
            setTextColor(Color.parseColor("#F59E0B"))
            textSize = 12f
        }

        container.addView(titleTv)
        container.addView(routeTv)
        container.addView(metricsTv)

        val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            typeFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 90
        }

        overlayView = container
        windowManager?.addView(container, params)
        handler.postDelayed(removeRunnable, 10_000L)
    }

    private fun removeOverlay() {
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayView = null
    }

    private fun startForegroundNotification() {
        val channelId = "copilot_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Copilot Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("Copilot Ridesharing Pro")
                .setContentText("Serviciu activ pentru afișare oferte")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Copilot Ridesharing Pro")
                .setContentText("Serviciu activ pentru afișare oferte")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build()
        }

        startForeground(101, notification)
    }

    override fun onDestroy() {
        handler.removeCallbacks(removeRunnable)
        removeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
