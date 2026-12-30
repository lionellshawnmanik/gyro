package app.freecam
import android.accessibilityservice.*
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.*

/** Menerjemahkan perintah HP 1 menjadi sentuhan pada kontrol Freecam milik game. */
class Control : AccessibilityService() {
  companion object { @Volatile var instance: Control? = null }
  private val names = listOf("stick", "look", "up", "down", "faster", "slower", "shift")
  private val h = Handler(Looper.getMainLooper())
  private val strokes = HashMap<String, Pair<StrokeDescription, PointF>>()
  private val markers = ArrayList<View>()
  private var msg = JSONObject(); private var seen = 0L; private var time = 0.0
  private var dx = 0f; private var dy = 0f; private var look: PointF? = null

  private val wm get() = getSystemService(WindowManager::class.java)
  private fun screen() = android.util.DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }
  private fun pos(n: String): PointF {
    val p = getSharedPreferences("map", 0); val i = names.indexOf(n); val d = screen()
    return PointF(p.getFloat("${n}x", if (i == 0) .15f else if (i == 1) .65f else .9f) * d.widthPixels,
      p.getFloat("${n}y", if (i == 0) .7f else if (i == 1) .4f else .15f * (i - 1)) * d.heightPixels)
  }

  fun release() { h.post { seen = 0 } }

  fun input(m: JSONObject) { h.post {
    msg = m; seen = SystemClock.uptimeMillis()
    val t = m.optDouble("t"); val dt = (t - time).coerceIn(0.0, 0.05).toFloat(); time = t
    val zoom = when (m.optInt("zoom")) { in -20..-3 -> .5f; in -2..2 -> 1f; in 3..9 -> 2f; else -> 5f }
    val k = m.optInt("sens", 700) / zoom
    var x = m.optDouble("px").toFloat() * 2 / zoom; var y = m.optDouble("py").toFloat() * 2 / zoom
    if (m.optBoolean("on")) {
      val g = m.getJSONArray("g"); val a = m.getJSONArray("a")
      val v = FloatArray(3) { g.getDouble(it).toFloat() }.map { if (abs(it) < .02f) 0f else it }
      val up = FloatArray(3) { a.getDouble(it).toFloat() }
      val len = sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]).coerceAtLeast(.1f)
      val yaw = (v[0] * up[0] + v[1] * up[1] + v[2] * up[2]) / len
      val pitch = -sign(up[0]) * v[1]
      x -= yaw * k * dt; y -= pitch * k * dt
    }
    if (m.optBoolean("shake")) { val p = m.optDouble("power").toFloat(); x += p * (Math.random().toFloat() - .5f) * 4; y += p * (Math.random().toFloat() - .5f) * 4 }
    val s = 1f - m.optInt("smooth") * .08f
    dx += x; dy += y; smooth = s
    if (m.optBoolean("center")) { dx = 0f; dy = 0f }
  } }
  private var smooth = 1f

  private fun tick() {
    val want = HashMap<String, PointF>()
    if (SystemClock.uptimeMillis() - seen < 300 && markers.size <= 1) {
      val dolly = msg.optJSONArray("dolly")?.toString() ?: ""
      fun key(n: String) = msg.optBoolean(n) || dolly.contains("\"$n\"")
      val x = (if (key("rt")) 1 else 0) - (if (key("lf")) 1 else 0)
      val y = (if (key("bk")) 1 else 0) - (if (key("fw")) 1 else 0)
      if (x != 0 || y != 0) pos("stick").let { c ->
        val r = screen().heightPixels * .12f
        want["stick"] = if ("stick" in strokes) PointF(c.x + x * r, c.y + y * r) else c
      }
      for (n in names.drop(2)) if (key(n)) want[n] = pos(n)
      if (abs(dx) + abs(dy) > 1) {
        val c = pos("look"); val from = look
        if (from == null || "look" !in strokes) { look = c; want["look"] = c }
        else if (hypot(from.x - c.x, from.y - c.y) < screen().heightPixels * .25f) {
          val p = PointF((from.x + dx * smooth).coerceAtLeast(1f), (from.y + dy * smooth).coerceAtLeast(1f))
          dx *= 1 - smooth; dy *= 1 - smooth; look = p; want["look"] = p
        }
      }
    } else { dx = 0f; dy = 0f }
    val b = GestureDescription.Builder(); var n = 0
    for (key in (strokes.keys + want.keys).toSet()) {
      val old = strokes[key]; val to = want[key] ?: old!!.second; val from = old?.second ?: to
      val path = Path().apply { moveTo(from.x, from.y); lineTo(to.x, to.y) }
      val keep = key in want
      val st = old?.first?.continueStroke(path, 0, 30, keep) ?: StrokeDescription(path, 0, 30, true)
      b.addStroke(st); n++
      if (keep) strokes[key] = st to to else strokes.remove(key)
    }
    if (n == 0 || !dispatchGesture(b.build(), object : GestureResultCallback() {
        override fun onCompleted(g: GestureDescription?) { h.post(::tick) }
        override fun onCancelled(g: GestureDescription?) { strokes.clear(); h.postDelayed(::tick, 50) }
      }, h)) { strokes.clear(); h.postDelayed(::tick, 30) }
  }

  private fun marker(text: String, at: PointF, tap: (() -> Unit)?) {
    val v = TextView(this).apply { this.text = text; setTextColor(Color.WHITE); setBackgroundColor(0xAA000000.toInt()); setPadding(24, 16, 24, 16) }
    val p = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
    p.gravity = Gravity.TOP or Gravity.LEFT; p.x = at.x.toInt(); p.y = at.y.toInt()
    if (tap != null) v.setOnClickListener { tap() } else v.setOnTouchListener { _, e ->
      p.x = e.rawX.toInt() - v.width / 2; p.y = e.rawY.toInt() - v.height / 2; wm.updateViewLayout(v, p)
      if (e.action == MotionEvent.ACTION_UP) {
        val d = screen()
        getSharedPreferences("map", 0).edit().putFloat("${text}x", e.rawX / d.widthPixels).putFloat("${text}y", e.rawY / d.heightPixels).apply()
      }
      true
    }
    wm.addView(v, p); markers.add(v)
  }

  private fun toggle() {
    if (markers.size > 1) while (markers.size > 1) wm.removeView(markers.removeAt(1))
    else for (n in names) marker(n, pos(n), null)
  }

  override fun onServiceConnected() { instance = this; marker("⚙ peta", PointF(0f, 0f)) { toggle() }; h.post(::tick) }
  override fun onUnbind(i: android.content.Intent?): Boolean { instance = null; h.removeCallbacksAndMessages(null); markers.forEach { wm.removeView(it) }; markers.clear(); return false }
  override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
  override fun onInterrupt() {}
}
