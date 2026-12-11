package com.ming.tftmeta.ocr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.ming.tftmeta.R
import com.ming.tftmeta.util.AppVisibility
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Foreground service that mirrors the screen through MediaProjection and OCRs it every
 * ~1.8 s (plus explicit quick scans). Nothing leaves the device.
 */
class ScreenCaptureService : LifecycleService() {

    companion object {
        const val ACTION_START = "com.ming.tftmeta.ocr.START"
        const val ACTION_STOP = "com.ming.tftmeta.ocr.STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val CHANNEL_ID = "tft_capture_channel"
        private const val NOTIF_ID = 1002
        private const val SCAN_INTERVAL_MS = 3500L
        private const val TAG = "TFT-OCR"
        const val ACTION_QUICK_SCAN = "com.ming.tftmeta.ocr.QUICK_SCAN"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scanMutex = Mutex()
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var regions: ScreenRegions? = null
    private var jobs: Job? = null
    private var lastQuickScan = 0L
    private val errorHandler = CoroutineExceptionHandler { _, _ -> /* keep the scan loop alive */ }

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return runCatching {
            when (intent?.action) {
                ACTION_STOP -> {
                    stopSelf()
                    START_NOT_STICKY
                }
                ACTION_QUICK_SCAN -> {
                    GameStateBus.requestQuickScan()
                    START_NOT_STICKY
                }
                else -> startCapture(intent)
            }
        }.onFailure { Log.e(TAG, "onStartCommand lỗi: ${it.stackTraceToString().take(1200)}") }
            .getOrDefault(START_NOT_STICKY)
    }

    private fun startCapture(intent: Intent?): Int {
        // Stop any previous capture first so we never keep a stale projection.
        stopCaptureInner()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (data == null || resultCode == 0) {
            Log.w(TAG, "startCapture thiếu dữ liệu MediaProjection (code=$resultCode data=${data != null})")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startForegroundWithType(buildNotification())
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (projection == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val point = android.graphics.Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getSize(point)
        val width = point.x.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val height = point.y.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        Log.i(TAG, "Bắt đầu capture ${width}x${height} @${resources.displayMetrics.densityDpi}dpi")
        regions = ScreenRegionCalibrator.calibrate(width, height)
        handlerThread = HandlerThread("tft-ocr").also { it.start() }
        val handler = Handler(handlerThread!!.looper)

        // No OnImageAvailableListener: it used to drain and close every frame before
        // performScan() could acquire one, so live OCR never ran. acquireLatestImage()
        // already discards older queued frames.
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 4)
        // Android 14+ requires the callback to be registered BEFORE createVirtualDisplay.
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))
        virtualDisplay = projection!!.createVirtualDisplay(
            "TFTMetaScan", width, height, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, handler
        )
        Log.i(TAG, "Virtual display: $virtualDisplay")

        GameStateBus.setRunning(true)
        startScanLoop()
        Log.i(TAG, "Vòng quét đã chạy")
        return START_NOT_STICKY
    }

    private fun stopCaptureInner() {
        jobs?.cancel()
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        handlerThread?.quitSafely()
        jobs = null
        virtualDisplay = null
        imageReader = null
        projection = null
        handlerThread = null
        regions = null
        GameStateBus.setRunning(false)
    }

    /** Skip OCR while our own UI is open, the screen is off, or the device is locked. */
    private fun shouldSkipScan(): Boolean {
        if (AppVisibility.activityResumed) return true
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!power.isInteractive) return true
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return keyguard.isKeyguardLocked
    }

    private fun startScanLoop() {
        jobs?.cancel()
        jobs = scope.launch(Dispatchers.Default + SupervisorJob() + errorHandler) {
            Log.i(TAG, "Scan loop bắt đầu")
            while (isActive) {
                try { delay(SCAN_INTERVAL_MS) } catch (_: Exception) { break }
                if (shouldSkipScan()) continue
                try { performScan() } catch (e: Exception) { Log.w(TAG, "performScan lỗi: ${e.message}") }
            }
            Log.i(TAG, "Scan loop kết thúc")
        }
        scope.launch(Dispatchers.Default + errorHandler) {
            GameStateBus.quickScanRequested.collect { token ->
                if (token != 0L && token != lastQuickScan) {
                    lastQuickScan = token
                    try { performScan() } catch (e: Exception) { /* keep alive */ }
                }
            }
        }
    }

    private suspend fun performScan() = scanMutex.withLock {
        val reader = imageReader ?: return@withLock
        val currentRegions = regions ?: return@withLock
        val image = reader.acquireLatestImage() ?: run {
            Log.d(TAG, "Chưa có khung hình từ MediaProjection")
            return@withLock
        }
        val bitmap = try {
            imageToBitmap(image)
        } finally {
            image.close()
        }
        if (bitmap == null) {
            Log.w(TAG, "Không chuyển được khung hình sang Bitmap")
            return@withLock
        }
        val size = "${bitmap.width}x${bitmap.height}"
        val snapshot = try {
            GameStateAnalyzer.analyze(bitmap, currentRegions)
        } catch (e: Exception) {
            Log.w(TAG, "Lỗi phân tích khung hình: ${e.message}")
            GameSnapshot(capturedAt = System.currentTimeMillis())
        } finally {
            bitmap.recycle()
        }
        Log.d(TAG, "Quét xong $size: ${snapshot.kind}, lõi=${snapshot.augments.size}")
        GameStateBus.post(snapshot)
    }

    /**
     * Converts an RGBA_8888 ImageReader frame into a Bitmap, honoring rowStride so
     * devices with padded rows don't crash or produce skewed images.
     */
    private fun imageToBitmap(image: Image): Bitmap? {
        if (image.format != PixelFormat.RGBA_8888) return null
        val plane = image.planes[0] ?: return null
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride.coerceAtLeast(1)
        val pixels = IntArray(width * height)
        try {
            if (pixelStride == 4 && rowStride == width * 4) {
                // Fast path: rows are tightly packed, read 4 bytes at once.
                buffer.asIntBuffer().get(pixels)
                // RGBA in memory is AABBGGRR as a little-endian int; Bitmap wants ARGB.
                for (i in pixels.indices) {
                    val v = pixels[i]
                    pixels[i] = (v and 0xFF00FF00.toInt()) or
                        ((v and 0x00FF0000) ushr 16) or ((v and 0x000000FF) shl 16)
                }
            } else {
                var idx = 0
                for (y in 0 until height) {
                    buffer.position(y * rowStride)
                    for (x in 0 until width) {
                        val r = buffer.get().toInt() and 0xFF
                        val g = buffer.get().toInt() and 0xFF
                        val b = buffer.get().toInt() and 0xFF
                        val a = buffer.get().toInt() and 0xFF
                        pixels[idx++] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "imageToBitmap lỗi: ${e.message}")
            return null
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Quét màn hình TFT", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("Đọc màn hình TFT đang bật")
        .setContentText("Quét màn hình định kỳ để gợi ý xoay bài và đánh giá lõi.")
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setOngoing(true)
        .build()

    private fun startForegroundWithType(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        stopCaptureInner()
        scope.cancel()
        super.onDestroy()
    }
}
