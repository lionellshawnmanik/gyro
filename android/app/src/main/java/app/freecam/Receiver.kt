package app.freecam
import android.app.*
import android.content.Intent
import android.content.res.Configuration
import android.media.projection.MediaProjection
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import okhttp3.*
import org.json.*
import org.webrtc.*

class Receiver : Service() {
  companion object {
    var instance: Receiver? = null
    @Volatile var qr: String? = null
    @Volatile var status = "Disconnected"
    @Volatile var pending = false
  }
  private val egl by lazy { EglBase.create() }
  private var ws: WebSocket? = null
  private var pc: PeerConnection? = null
  private var capturer: ScreenCapturerAndroid? = null
  private var ice = JSONArray()
  private lateinit var data: Intent
  override fun onBind(i: Intent?): IBinder? = null

  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
    if (i?.action == "stop" || i == null) { stopSelf(); return START_NOT_STICKY }
    if (instance != null) return START_NOT_STICKY
    instance = this
    getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("s", "Sesi", 2))
    val stop = PendingIntent.getService(this, 0, Intent(this, Receiver::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    startForeground(1, Notification.Builder(this, "s").setSmallIcon(android.R.drawable.ic_menu_camera)
      .setContentTitle("Freecam: layar sedang dibagikan").addAction(Notification.Action.Builder(null, "Hentikan", stop).build()).build())
    data = i.getParcelableExtra("data")!!
    val url = i.getStringExtra("url")!!
    status = "Connecting"
    ws = OkHttpClient.Builder().pingInterval(15, java.util.concurrent.TimeUnit.SECONDS).build()
      .newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
        override fun onOpen(w: WebSocket, r: Response) { w.send("""{"type":"create"}""") }
        override fun onFailure(w: WebSocket, t: Throwable, r: Response?) { status = "Disconnected: ${t.message}"; qr = null; stopSelf() }
        override fun onMessage(w: WebSocket, text: String) {
          val m = JSONObject(text)
          when (m.getString("type")) {
            "created" -> { ice = m.getJSONArray("ice"); qr = JSONObject().put("u", url).put("t", m.getString("token")).toString(); status = "Pindai QR ini dengan HP 1" }
            "request" -> { qr = null; pending = true; status = "HP 1 meminta akses. Buka aplikasi untuk menyetujui." }
            "end" -> stopSelf()
            "signal" -> if (m.has("sdp")) pc?.setRemoteDescription(Sdp(), SessionDescription(SessionDescription.Type.ANSWER, m.getString("sdp")))
              else m.getJSONObject("ice").let { pc?.addIceCandidate(IceCandidate(it.getString("sdpMid"), it.getInt("sdpMLineIndex"), it.getString("candidate"))) }
          }
        }
      })
    return START_NOT_STICKY
  }

  private fun signal(o: JSONObject) { ws?.send(o.put("type", "signal").toString()) }

  private fun size(): Pair<Int, Int> {
    val d = DisplayMetrics()
    @Suppress("DEPRECATION") getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(d)
    val k = 1280f / maxOf(d.widthPixels, d.heightPixels)
    return (d.widthPixels * k).toInt() / 2 * 2 to (d.heightPixels * k).toInt() / 2 * 2
  }

  fun accept() {
    pending = false
    PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(applicationContext).createInitializationOptions())
    val factory = PeerConnectionFactory.builder()
      .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
      .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
    val servers = (0 until ice.length()).map { ice.getJSONObject(it) }.map {
      PeerConnection.IceServer.builder(it.getString("urls")).setUsername(it.optString("username")).setPassword(it.optString("credential")).createIceServer()
    }
    pc = factory.createPeerConnection(PeerConnection.RTCConfiguration(servers), object : PeerConnection.Observer {
      override fun onIceCandidate(c: IceCandidate) = signal(JSONObject().put("ice",
        JSONObject().put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex)))
      override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
        status = when (s.name) { "CONNECTED", "COMPLETED" -> "Connected"; "DISCONNECTED", "FAILED" -> "Reconnecting"; else -> "Connecting" }
        if (s.name != "CONNECTED" && s.name != "COMPLETED") Control.instance?.release()
        if (s.name == "FAILED") { pc?.restartIce(); offer() }
      }
      override fun onSignalingChange(s: PeerConnection.SignalingState) {}
      override fun onIceConnectionReceivingChange(b: Boolean) {}
      override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
      override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
      override fun onAddStream(s: MediaStream) {}
      override fun onRemoveStream(s: MediaStream) {}
      override fun onDataChannel(d: DataChannel) {}
      override fun onRenegotiationNeeded() {}
    })!!
    val source = factory.createVideoSource(true)
    capturer = ScreenCapturerAndroid(data, object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }).also {
      it.initialize(SurfaceTextureHelper.create("cap", egl.eglBaseContext), this, source.capturerObserver)
      val (w, h) = size(); it.startCapture(w, h, 30)
    }
    pc!!.addTrack(factory.createVideoTrack("screen", source), listOf("s"))
    val dc = pc!!.createDataChannel("ctl", DataChannel.Init().apply { ordered = false; maxRetransmits = 0 })
    dc.registerObserver(object : DataChannel.Observer {
      override fun onBufferedAmountChange(n: Long) {}
      override fun onStateChange() {}
      override fun onMessage(b: DataChannel.Buffer) {
        val bytes = ByteArray(b.data.remaining()); b.data.get(bytes)
        Control.instance?.input(JSONObject(String(bytes)))
      }
    })
    offer()
  }

  private fun offer() {
    pc?.createOffer(object : Sdp() {
      override fun onCreateSuccess(d: SessionDescription) { pc?.setLocalDescription(Sdp(), d); signal(JSONObject().put("sdp", d.description)) }
    }, MediaConstraints())
  }

  override fun onConfigurationChanged(c: Configuration) { val (w, h) = size(); capturer?.changeCaptureFormat(w, h, 30) }

  override fun onDestroy() {
    Control.instance?.release()
    ws?.send("""{"type":"end"}"""); ws?.close(1000, null)
    capturer?.stopCapture(); pc?.close()
    instance = null; qr = null; pending = false; status = "Disconnected"
  }
}

open class Sdp : SdpObserver {
  override fun onCreateSuccess(d: SessionDescription) {}
  override fun onSetSuccess() {}
  override fun onCreateFailure(e: String) {}
  override fun onSetFailure(e: String) {}
}
