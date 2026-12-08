package com.ming.tftmeta.ocr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.ming.tftmeta.R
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
        private const val SCAN_INTERVAL_MS = 1800L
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
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) {
            GameStateBus.setRunning(true)
            return START_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundWithType(buildNotification())
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (projection == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        regions = ScreenRegionCalibrator.calibrate(width, height)
        handlerThread = HandlerThread("tft-ocr").also { it.start() }
        val handler = Handler(handlerThread!!.looper)

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader -> reader.acquireLatestImage()?.close() }, handler)
        }
        virtualDisplay = projection!!.createVirtualDisplay(
            "TFTMetaScan", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, handler
        )
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))

        GameStateBus.setRunning(true)
        startScanLoop()
        return START_STICKY
    }

    private fun startScanLoop() {
        jobs?.cancel()
        jobs = scope.launch(Dispatchers.Default + SupervisorJob() + errorHandler) {
            while (isActive) {
                delay(SCAN_INTERVAL_MS)
                performScan()
            }
        }
        scope.launch(Dispatchers.Default + errorHandler) {
            GameStateBus.quickScanRequested.collect { token ->
                if (token != 0L && token != lastQuickScan) {
                    lastQuickScan = token
                    performScan()
                }
            }
        }
    }

    private suspend fun performScan() = scanMutex.withLock {
        val reader = imageReader ?: return@withLock
        val currentRegions = regions ?: return@withLock
        val image = reader.acquireLatestImage() ?: return@withLock
        val bitmap = try {
            Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { out ->
                val plane = image.planes[0]
                plane.buffer.rewind()
                out.copyPixelsFromBuffer(plane.buffer)
            }
        } finally {
            image.close()
        }
        val snapshot = GameStateAnalyzer.analyze(bitmap, currentRegions)
        bitmap.recycle()
        GameStateBus.post(snapshot)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Quét màn hình TFT", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("Đọc màn hình TFT đang bật")
        .setContentText("Quét mỗi 1.8 giây để gợi ý xoay bài và đánh giá lõi.")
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
        jobs?.cancel()
        scope.cancel()
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        handlerThread?.quitSafely()
        GameStateBus.setRunning(false)
        GameStateBus.post(com.ming.tftmeta.model.GameSnapshot())
        super.onDestroy()
    }
}
