package com.ellery.finder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.widget.*
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** A small camera window over other apps. It stays open and reads waybill QR codes one after another. */
class FloatScanner(private val ctx: Context, private val wm: WindowManager, private val onCode: (String) -> Unit, private val say: (String) -> Unit) {
    private var box: View? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var request: CaptureRequest.Builder? = null
    private var torch = false
    private var last = ""
    private var lastAt = 0L
    private val ui = Handler(Looper.getMainLooper())
    val isOpen get() = box != null
    private val idle = Runnable { say("Scanner closed to save battery"); close() }
    private fun stayAwake() { ui.removeCallbacks(idle); ui.postDelayed(idle, 180_000) }   // three minutes without a code

    fun close() {
        ui.removeCallbacks(idle)
        runCatching { session?.close() }; runCatching { camera?.close() }; runCatching { reader?.close() }
        thread?.quitSafely()
        box?.let { runCatching { wm.removeView(it) } }
        box = null; camera = null; session = null; reader = null; thread = null; request = null; torch = false
    }

    fun open() {
        if (box != null) return
        val w = Ui.dp(ctx, 210); val h = Ui.dp(ctx, 280); val pad = Ui.dp(ctx, 8)
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Ui.round(0xF21C1C1E.toInt(), Ui.dp(ctx, 24).toFloat()); setPadding(pad, pad, pad, pad); elevation = 16f }
        val bar = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        fun text(t: String) = TextView(ctx).apply { this.text = t; textSize = 14f; setTextColor(Color.WHITE); setPadding(pad, pad / 2, pad, pad) }
        val title = text("⠿ Scan QR")
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(text("Light").apply { setOnClickListener { light() }; Ui.press(this) })
        bar.addView(text("✕").apply { setOnClickListener { close() }; Ui.press(this) })
        val view = TextureView(ctx)
        root.addView(bar, LinearLayout.LayoutParams(w, -2))
        root.addView(view, LinearLayout.LayoutParams(w, h))

        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; x = Ui.dp(ctx, 8); y = Ui.dp(ctx, 120) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        title.setOnTouchListener { _, e ->                       // drag by the title (x counts from the right edge)
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> { lp.x = ox - (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(root, lp) }
            }
            true
        }
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, width: Int, height: Int) = start(s)
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
        wm.addView(root, lp); box = root; stayAwake(); Ui.popIn(root, -Ui.dp(ctx, 32).toFloat())
    }

    private fun light() {
        val r = request ?: return
        torch = !torch
        r.set(CaptureRequest.FLASH_MODE, if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
        runCatching { session?.setRepeatingRequest(r.build(), null, thread?.let { Handler(it.looper) }) }
    }

    @SuppressLint("MissingPermission")
    private fun start(texture: SurfaceTexture) {
        try {
            val mgr = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = mgr.cameraIdList.firstOrNull { mgr.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: mgr.cameraIdList[0]
            val sizes = mgr.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888)
            val size = sizes?.filter { it.width * 3 == it.height * 4 && it.width <= 1600 }?.maxByOrNull { it.width } ?: android.util.Size(640, 480)
            val t = HandlerThread("scan").apply { start() }; thread = t
            val bg = Handler(t.looper)
            texture.setDefaultBufferSize(size.width, size.height)
            val preview = Surface(texture)
            val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2); reader = r
            r.setOnImageAvailableListener({ read(it) }, bg)
            mgr.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(c: CameraDevice) {
                    if (box == null) { c.close(); return }
                    camera = c
                    val req = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(preview); addTarget(r.surface); set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) }
                    request = req
                    @Suppress("DEPRECATION")
                    c.createCaptureSession(listOf(preview, r.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) { session = s; runCatching { s.setRepeatingRequest(req.build(), null, bg) } }
                        override fun onConfigureFailed(s: CameraCaptureSession) { ui.post { say("The camera could not start."); close() } }
                    }, bg)
                }
                override fun onDisconnected(c: CameraDevice) { ui.post { close() } }
                override fun onError(c: CameraDevice, error: Int) { ui.post { say("Camera error $error"); close() } }
            }, bg)
        } catch (e: Exception) {
            say("Camera not available. Open the Ellery app, allow Camera, then stop and start the bubble."); close()
        }
    }

    private fun read(r: ImageReader) {
        val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
        try {
            val plane = img.planes[0]; val stride = plane.rowStride
            val data = ByteArray(stride * img.height)
            plane.buffer.get(data, 0, minOf(plane.buffer.remaining(), data.size))
            val src = PlanarYUVLuminanceSource(data, stride, img.height, 0, 0, img.width, img.height, false)
            val text = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), mapOf(DecodeHintType.TRY_HARDER to true)).text
            val now = SystemClock.uptimeMillis()
            if (text != last || now - lastAt > 5000) ui.post { if (box != null) { stayAwake(); onCode(text) } }   // the same label is read once
            last = text; lastAt = now
        } catch (e: Exception) {
            // no code in this frame
        } finally {
            img.close()
        }
    }
}
