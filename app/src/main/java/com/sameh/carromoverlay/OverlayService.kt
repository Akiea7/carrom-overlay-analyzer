package com.sameh.carromoverlay

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.Image
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerThread = HandlerThread("OverlayDetectorThread").apply { start() }
    private val workerHandler = Handler(workerThread.looper)

    private var bubbleView: View? = null
    private var panelView: View? = null
    private var renderer: OverlayRenderer? = null
    private var capture: ProjectionCapture? = null

    private var lastDetectMs = 0L
    @Volatile
    private var isDetecting = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(101, buildNotification())
        addOverlayCanvas()
        addFloatingBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = intent?.getParcelableExtra("DATA")

        if (code == Activity.RESULT_OK && data != null && capture == null) {
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(code, data)
            capture = ProjectionCapture(projection).also { cap ->
                cap.start { reader ->
                    val now = SystemClock.elapsedRealtime()
                    if (isDetecting || now - lastDetectMs < 350L) {
                        reader.acquireLatestImage()?.close()
                        return@start
                    }
                    val image = reader.acquireLatestImage() ?: return@start
                    lastDetectMs = now
                    isDetecting = true
                    workerHandler.post {
                        try {
                            processFrame(image)
                        } finally {
                            image.close()
                            isDetecting = false
                        }
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun processFrame(image: Image) {
        val currentRenderer = renderer ?: return
        val rect = RectF(currentRenderer.boardRect)
        val bitmap = imageToBitmap(image) ?: return

        try {
            val detected = BoardDetector.detect(bitmap, rect) ?: return

            // استخدام piecePoints (قائمة Vec2) بدلاً من pieces (قائمة Piece)
            // لأن computeShots تتوقع List<Vec2>
            val shots = BoardGeometry.computeShots(
                striker = detected.striker,
                targets = detected.piecePoints,
                maxResults = 4
            )

            mainHandler.post {
                currentRenderer.strikerPos = detected.striker
                currentRenderer.detectedPieces = detected.pieces // الآن List<Piece>
                currentRenderer.shots = shots
                currentRenderer.invalidate()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val width = image.width
        val height = image.height
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val buffer = plane.buffer
        buffer.rewind()
        val raw = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) raw else {
            val cropped = Bitmap.createBitmap(raw, 0, 0, width, height)
            raw.recycle()
            cropped
        }
    }

    private fun addOverlayCanvas() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        renderer = OverlayRenderer(this).apply {
            shots = BoardGeometry.computeShots(
                striker = strikerPos,
                targets = listOf(Vec2(0.32f, 0.42f), Vec2(0.71f, 0.36f)),
                maxResults = 3
            )
        }
        windowManager.addView(renderer, params)
    }

    private fun addFloatingBubble() {
        val params = WindowManager.LayoutParams(
            140,
            140,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 300
        }

        val bubble = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_compass)
            setBackgroundColor(0xCC111827.toInt())
        }

        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        var longPressTriggered = false
        val longPressRunnable = Runnable {
            longPressTriggered = true
            toggleCalibrationPanel()
        }

        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        bubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    longPressTriggered = false
                    startX = params.x; startY = params.y
                    touchX = event.rawX; touchY = event.rawY
                    mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (kotlin.math.hypot(dx, dy) > 15f) {
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    windowManager.updateViewLayout(bubble, params)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!longPressTriggered && event.action == MotionEvent.ACTION_UP) {
                        val moved = kotlin.math.hypot(event.rawX - touchX, event.rawY - touchY)
                        if (moved < 15f) {
                            renderer?.let {
                                it.showGuides = !it.showGuides
                                it.invalidate()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = bubble
        windowManager.addView(bubble, params)
    }

    private fun toggleCalibrationPanel() {
        if (panelView != null) {
            windowManager.removeView(panelView)
            panelView = null
            return
        }

        val currentRenderer = renderer ?: return

        fun refreshShots() {
            currentRenderer.shots = BoardGeometry.computeShots(
                striker = currentRenderer.strikerPos,
                targets = currentRenderer.detectedPieces.map { it.pos }.ifEmpty {
                    listOf(Vec2(0.32f, 0.42f), Vec2(0.71f, 0.36f))
                },
                maxResults = 4
            )
            currentRenderer.invalidate()
        }

        fun makeBtn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFF1F2937.toInt())
            setOnClickListener { onClick() }
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xDD0F172A.toInt())
            setPadding(8, 6, 8, 6)
            addView(makeBtn("▲") {
                currentRenderer.boardRect.offset(0f, -0.02f)
                refreshShots()
            })
            addView(makeBtn("▼") {
                currentRenderer.boardRect.offset(0f, 0.02f)
                refreshShots()
            })
            addView(makeBtn("+") {
                currentRenderer.boardRect.inset(-0.02f, -0.02f)
                refreshShots()
            })
            addView(makeBtn("-") {
                currentRenderer.boardRect.inset(0.02f, 0.02f)
                refreshShots()
            })
            addView(makeBtn("◀") {
                currentRenderer.strikerPos = Vec2(
                    (currentRenderer.strikerPos.x - 0.05f).coerceIn(0.18f, 0.82f),
                    currentRenderer.strikerPos.y
                )
                refreshShots()
            })
            addView(makeBtn("▶") {
                currentRenderer.strikerPos = Vec2(
                    (currentRenderer.strikerPos.x + 0.05f).coerceIn(0.18f, 0.82f),
                    currentRenderer.strikerPos.y
                )
                refreshShots()
            })
            addView(makeBtn("✕") { toggleCalibrationPanel() })
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        panelView = bar
        windowManager.addView(bar, params)
    }

    private fun buildNotification(): Notification {
        val channelId = "carrom_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Overlay Service", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return Notification.Builder(this, channelId)
            .setContentTitle("Carrom Overlay Active")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        workerThread.quitSafely()
        capture?.stop()
        panelView?.let { windowManager.removeView(it) }
        bubbleView?.let { windowManager.removeView(it) }
        renderer?.let { windowManager.removeView(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
