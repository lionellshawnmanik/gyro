package app.freecam
import android.app.*
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import android.widget.*
import com.google.zxing.integration.android.IntentIntegrator
import org.json.JSONObject

class Main : Activity() {
  private var web: WebView? = null
  override fun onCreate(s: Bundle?) {
    super.onCreate(s)
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
    val url = EditText(this).apply { hint = "wss://server-anda"; setText(getPreferences(0).getString("url", "")) }
    fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
    box.addView(url)
    button("HP 1: Pindai QR (Controller)") { IntentIntegrator(this).setBeepEnabled(false).setOrientationLocked(false).initiateScan() }
    button("HP 2: Aktifkan layanan kontrol") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    button("HP 2: Buat sesi (Receiver)") {
      val u = url.text.toString().trim()
      if (!u.startsWith("wss://")) { url.error = "Harus wss://"; return@button }
      getPreferences(0).edit().putString("url", u).apply()
      if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
      startActivityForResult((getSystemService(MediaProjectionManager::class.java)).createScreenCaptureIntent(), 7)
    }
    button("HP 2: Akhiri sesi") { stopService(Intent(this, Receiver::class.java)) }
    setContentView(box)
  }

  override fun onActivityResult(code: Int, result: Int, data: Intent?) {
    if (code == 7) {
      if (result != RESULT_OK || data == null) return
      startForegroundService(Intent(this, Receiver::class.java).putExtra("data", data)
        .putExtra("url", getPreferences(0).getString("url", "")))
      startActivity(Intent(this, Pairing::class.java))
      return
    }
    val text = IntentIntegrator.parseActivityResult(code, result, data)?.contents ?: return
    val q = runCatching { JSONObject(text) }.getOrNull()
    if (q == null || !q.optString("u").startsWith("wss://")) { Toast.makeText(this, "QR tidak valid", Toast.LENGTH_LONG).show(); return }
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    web = WebView(this).apply {
      settings.javaScriptEnabled = true
      settings.mediaPlaybackRequiresUserGesture = false
      addJavascriptInterface(object { @JavascriptInterface fun pairing() = q.toString() }, "App")
      loadDataWithBaseURL("https://app.freecam/", assets.open("controller.html").reader().readText(), "text/html", "utf-8", null)
    }
    setContentView(web)
  }
  override fun onDestroy() { web?.destroy(); super.onDestroy() }
}
