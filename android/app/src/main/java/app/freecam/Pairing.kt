package app.freecam
import android.app.*
import android.os.*
import android.widget.*
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder

/** Menampilkan QR sesi dan meminta persetujuan pengguna HP 2. */
class Pairing : Activity() {
  private val h = Handler(Looper.getMainLooper())
  private var asked = false
  override fun onCreate(s: Bundle?) {
    super.onCreate(s)
    val img = ImageView(this); val label = TextView(this).apply { textSize = 18f; gravity = 17 }
    setContentView(LinearLayout(this).apply { orientation = 1; gravity = 17; addView(img); addView(label) })
    var shown: String? = null
    h.post(object : Runnable { override fun run() {
      label.text = Receiver.status
      val qr = Receiver.qr
      if (qr != shown) { shown = qr; img.setImageBitmap(qr?.let { BarcodeEncoder().encodeBitmap(it, BarcodeFormat.QR_CODE, 700, 700) }) }
      if (Receiver.pending && !asked) {
        asked = true
        AlertDialog.Builder(this@Pairing).setTitle("Izinkan controller?")
          .setMessage("HP ini akan menampilkan layarnya dan menerima sentuhan dari HP tersebut.")
          .setCancelable(false)
          .setPositiveButton("Izinkan") { _, _ -> Receiver.instance?.accept() }
          .setNegativeButton("Tolak") { _, _ -> Receiver.instance?.stopSelf(); finish() }.show()
      }
      h.postDelayed(this, 500)
    } })
  }
  override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
