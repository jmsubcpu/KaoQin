package com.work.kaoqin.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.exifinterface.media.ExifInterface
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.TimeU
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class PunchCameraActivity : AppCompatActivity() {

    private var imageCapture: ImageCapture? = null
    private var executor: ExecutorService? = null
    private var capturing = false
    private var resultDelivered = false
    private var dialogShown = false
    private var targetDate = ""
    private var targetSlot = 0

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else showNoCameraDialog("没有相机权限")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_punch_camera)

        val overlay = findViewById<View>(R.id.overlay)
        val pl = overlay.paddingLeft
        val pt = overlay.paddingTop
        val pr = overlay.paddingRight
        val pb = overlay.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(overlay) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(pl + bars.left, pt + bars.top, pr + bars.right, pb + bars.bottom)
            insets
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        targetSlot = intent.getIntExtra("slot", 0)
        targetDate = intent.getStringExtra("date") ?: LocalDate.now().toString()
        val a = application as App
        val meta = a.repo.getDayMeta(targetDate) ?: AttendanceCalc.ensureMeta(targetDate, a.repo, a.prefs)
        val slotLabel = a.prefs.slotNameOf(meta.shift, targetSlot)
        val slotTime = TimeU.slotTimeLabel(meta.times, targetSlot)
        findViewById<TextView>(R.id.tvSubtitle).text = "$slotLabel · 应 $slotTime"

        findViewById<View>(R.id.btnClose).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSkip).setOnClickListener { finishWithPhoto(null) }
        findViewById<View>(R.id.btnShutter).setOnClickListener { takePhoto() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isFinishing || isDestroyed) return@addListener
            try {
                val provider = future.get()
                if (!provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    showNoCameraDialog("未找到前置摄像头")
                    return@addListener
                }
                val previewView = findViewById<PreviewView>(R.id.previewView)
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)

                val rotation = if (Build.VERSION.SDK_INT >= 30) {
                    display?.rotation ?: 0
                } else {
                    @Suppress("DEPRECATION")
                    val r = windowManager.defaultDisplay.rotation
                    r
                }
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(30)
                    .setTargetRotation(rotation)
                    .build()

                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageCapture)
            } catch (e: Exception) {
                showNoCameraDialog("相机启动失败")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val ic = imageCapture
        if (ic == null) {
            Toast.makeText(this, "相机正在启动，请稍候再试", Toast.LENGTH_SHORT).show()
            return
        }
        if (capturing || resultDelivered) return
        capturing = true
        val btn = findViewById<View>(R.id.btnShutter)
        btn.isEnabled = false

        val raw = File(cacheDir, "capture_raw_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(raw).build()
        val ex = executor ?: Executors.newSingleThreadExecutor().also { executor = it }
        ic.takePicture(opts, ex, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val saved = processPhoto(raw)
                runOnUiThread {
                    capturing = false
                    btn.isEnabled = true
                    if (saved != null) {
                        finishWithPhoto(saved)
                    } else {
                        Toast.makeText(this@PunchCameraActivity, "照片处理失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread {
                    capturing = false
                    btn.isEnabled = true
                    Toast.makeText(this@PunchCameraActivity, "拍照失败：${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    /** 把原始照片压缩成约 160px 长边、低质量 JPEG，单张约几 KB。 */
    private fun processPhoto(raw: File): String? {
        if (!raw.exists()) return null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(raw.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val target = 160
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target || bounds.outHeight / (sample * 2) >= target) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeFile(raw.absolutePath, opts) ?: return null

            val orientation = try {
                ExifInterface(raw.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            }
            if (!matrix.isIdentity) {
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            }
            val longSide = maxOf(bmp.width, bmp.height)
            if (longSide > target) {
                val scale = target.toFloat() / longSide
                bmp = Bitmap.createScaledBitmap(
                    bmp,
                    maxOf(1, (bmp.width * scale).toInt()),
                    maxOf(1, (bmp.height * scale).toInt()),
                    true
                )
            }
            val dir = File(filesDir, "photos/" + targetDate.substring(0, 7))
            if (!dir.exists()) dir.mkdirs()
            val out = File(dir, "p_${targetDate}_${targetSlot}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 35, fos) }
            try { raw.delete() } catch (_: Exception) {}
            return out.absolutePath
        } catch (_: Exception) {
            return null
        }
    }

    private fun showNoCameraDialog(message: String) {
        if (isFinishing || isDestroyed || dialogShown || resultDelivered) return
        dialogShown = true
        AlertDialog.Builder(this)
            .setTitle("无法拍照")
            .setMessage("$message，可以改为只记录打卡时间（不拍照）。")
            .setPositiveButton("直接打卡") { _, _ -> finishWithPhoto(null) }
            .setNegativeButton("取消") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun finishWithPhoto(path: String?) {
        if (resultDelivered) return
        resultDelivered = true
        val data = Intent()
        if (path != null) data.putExtra("photo", path)
        data.putExtra("date", targetDate)
        data.putExtra("slot", targetSlot)
        setResult(RESULT_OK, data)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { executor?.shutdown() } catch (_: Exception) {}
    }
}