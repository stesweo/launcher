package life.furrer.l9

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.View
import life.furrer.nine.core.ui.Palette

private const val OFF = 0xFF4D4D4D.toInt()

/** The launcher's own status row: radios, ringer and notifications on the left, battery and its
 *  percentage on the right. Everything is drawn on a 16 dp high grid. */
class StatusIcons(context: Context) : View(context) {

    private val unit = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var percent = 0
    private var charging = false

    var notifications: List<Icon> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    fun onBroadcast(intent: Intent) {
        if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            percent = level * 100 / scale.coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (18 * unit).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(unit, unit)
        canvas.translate(0f, 1f)
        val end = width / unit
        val limit = end - 70f
        var x = 0f
        fun icon(w: Float, draw: () -> Unit) {
            if (x + w > limit) return
            canvas.save()
            canvas.translate(x, 0f)
            fill(Color.WHITE)
            draw()
            canvas.restore()
            x += w + 5f
        }

        if (Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0) {
            icon(16f) { plane(canvas) }
        } else {
            icon(17f) { signal(canvas) }
        }

        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        if (wifi.isWifiEnabled) icon(18f) { wifi(canvas, wifi) }

        val bluetooth = BluetoothAdapter.getDefaultAdapter()
        if (runCatching { bluetooth?.isEnabled }.getOrNull() == true) {
            val connected = runCatching {
                listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).any {
                    bluetooth?.getProfileConnectionState(it) == BluetoothProfile.STATE_CONNECTED
                }
            }.getOrDefault(false)
            icon(14f) { bluetooth(canvas, connected) }
        }

        val ringer = context.getSystemService(AudioManager::class.java).ringerMode
        if (ringer != AudioManager.RINGER_MODE_NORMAL) {
            icon(14f) { bell(canvas, ringer == AudioManager.RINGER_MODE_VIBRATE) }
        }

        notifications.forEach { item ->
            val drawable = runCatching { item.loadDrawable(context) }.getOrNull() ?: return@forEach
            icon(14f) {
                drawable.mutate().setTint(Color.WHITE)
                drawable.setBounds(0, 1, 14, 15)
                drawable.draw(canvas)
            }
        }

        battery(canvas, end)
        canvas.restore()
    }

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    private fun stroke(color: Int, width: Float = 1.6f) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = color
    }

    private fun cross(canvas: Canvas, x: Float, y: Float) {
        stroke(Color.WHITE, 1.5f)
        canvas.drawLine(x, y, x + 4f, y + 4f, paint)
        canvas.drawLine(x + 4f, y, x, y + 4f, paint)
    }

    private fun signal(canvas: Canvas) {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val ready = telephony?.simState == TelephonyManager.SIM_STATE_READY
        val bars = if (ready) telephony?.signalStrength?.level ?: 0 else 0
        for (i in 0 until 4) {
            fill(if (i < bars) Color.WHITE else OFF)
            canvas.drawRoundRect(i * 4.5f, 11f - i * 3f, i * 4.5f + 3f, 15f, 1f, 1f, paint)
        }
        if (!ready) {
            cross(canvas, 1f, 1f)
            return
        }
        val label = networkLabel(telephony) ?: return
        fill(Color.WHITE)
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 6f
        canvas.drawText(label, 0f, 5f, paint)
    }

    private fun networkLabel(telephony: TelephonyManager?): String? {
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return null
        return when (runCatching { telephony?.dataNetworkType }.getOrNull()) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA -> "3G"
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE -> "2G"
            else -> null
        }
    }

    private fun wifi(canvas: Canvas, wifi: WifiManager) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        var connected = false
        var online = false
        connectivity.allNetworks.forEach {
            val caps = connectivity.getNetworkCapabilities(it) ?: return@forEach
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                connected = true
                online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }
        // 1 = dot only, 2 = one arc, 3 = both arcs.
        val level = if (connected) 1 + WifiManager.calculateSignalLevel(wifi.connectionInfo.rssi, 3) else 0
        stroke(if (level >= 3) Color.WHITE else OFF, 2.2f)
        canvas.drawArc(-1f, 3f, 19f, 23f, 225f, 90f, false, paint)
        stroke(if (level >= 2) Color.WHITE else OFF, 2.2f)
        canvas.drawArc(3.5f, 7.5f, 14.5f, 18.5f, 225f, 90f, false, paint)
        fill(if (level >= 1) Color.WHITE else OFF)
        canvas.drawCircle(9f, 13f, 1.8f, paint)
        if (!online) cross(canvas, 1f, 10f)
    }

    private fun bluetooth(canvas: Canvas, connected: Boolean) {
        stroke(Color.WHITE, 1.5f)
        val rune = Path().apply {
            moveTo(3.5f, 4.5f)
            lineTo(10.5f, 11.5f)
            lineTo(7f, 15f)
            lineTo(7f, 1f)
            lineTo(10.5f, 4.5f)
            lineTo(3.5f, 11.5f)
        }
        canvas.drawPath(rune, paint)
        if (connected) {
            fill(Color.WHITE)
            canvas.drawCircle(1.2f, 8f, 1.2f, paint)
            canvas.drawCircle(12.8f, 8f, 1.2f, paint)
        }
    }

    private fun bell(canvas: Canvas, vibrate: Boolean) {
        if (vibrate) {
            stroke(Color.WHITE, 1.5f)
            canvas.drawRoundRect(4f, 2f, 10f, 14f, 1.5f, 1.5f, paint)
            canvas.drawLine(1f, 5f, 1f, 11f, paint)
            canvas.drawLine(13f, 5f, 13f, 11f, paint)
        } else {
            fill(Color.WHITE)
            canvas.drawArc(3f, 2f, 11f, 12f, 180f, 180f, true, paint)
            canvas.drawRect(3f, 6.5f, 11f, 11f, paint)
            canvas.drawRoundRect(1f, 10.5f, 13f, 12.5f, 1f, 1f, paint)
            canvas.drawCircle(7f, 14f, 1.5f, paint)
            stroke(Color.WHITE, 1.5f)
            canvas.drawLine(1f, 1f, 13f, 15f, paint)
        }
    }

    private fun plane(canvas: Canvas) {
        fill(Color.WHITE)
        val shape = Path().apply {
            moveTo(16f, 8f)
            lineTo(14f, 6.8f)
            lineTo(10f, 6.8f)
            lineTo(6.5f, 1f)
            lineTo(4.5f, 1f)
            lineTo(6.2f, 6.8f)
            lineTo(3f, 6.8f)
            lineTo(1.5f, 4.8f)
            lineTo(0f, 4.8f)
            lineTo(1f, 8f)
            lineTo(0f, 11.2f)
            lineTo(1.5f, 11.2f)
            lineTo(3f, 9.2f)
            lineTo(6.2f, 9.2f)
            lineTo(4.5f, 15f)
            lineTo(6.5f, 15f)
            lineTo(10f, 9.2f)
            lineTo(14f, 9.2f)
            close()
        }
        canvas.drawPath(shape, paint)
    }

    private fun battery(canvas: Canvas, end: Float) {
        val left = end - 26f
        stroke(Color.WHITE, 1.2f)
        canvas.drawRoundRect(left, 2.5f, left + 22f, 13.5f, 3.5f, 3.5f, paint)
        fill(Color.WHITE)
        canvas.drawRoundRect(left + 23f, 6f, left + 25f, 10f, 1f, 1f, paint)
        fill(
            when {
                charging -> Palette.GREEN
                percent < 20 -> Palette.RED
                else -> Color.WHITE
            },
        )
        val level = (18f * percent / 100f).coerceAtLeast(2f)
        canvas.drawRoundRect(left + 2f, 4.5f, left + 2f + level, 11.5f, 1.8f, 1.8f, paint)
        if (charging) {
            val bolt = Path().apply {
                moveTo(left + 13f, 1f)
                lineTo(left + 7f, 9f)
                lineTo(left + 10.5f, 9f)
                lineTo(left + 9f, 15f)
                lineTo(left + 15f, 7f)
                lineTo(left + 11.5f, 7f)
                close()
            }
            stroke(Color.BLACK, 2f)
            canvas.drawPath(bolt, paint)
            fill(Color.WHITE)
            canvas.drawPath(bolt, paint)
        }
        fill(Color.WHITE)
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = 12f
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("$percent%", left - 4f, 12.5f, paint)
        paint.textAlign = Paint.Align.LEFT
    }
}
