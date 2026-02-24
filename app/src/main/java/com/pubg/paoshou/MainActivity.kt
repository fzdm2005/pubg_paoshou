package com.pubg.paoshou

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.media.ExifInterface
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.pubg.paoshou.databinding.ActivityMainBinding
import com.pubg.paoshou.image.MapAnalyzer
import com.pubg.paoshou.view.ZoomableMapView
import java.io.File
import kotlin.math.hypot

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var imageCapture: ImageCapture? = null
    private var scaleMeterPerPx: Float? = null
    private var rulerPoint1: PointF? = null
    private var rulerPoint2: PointF? = null
    private var myPoint: PointF? = null
    private var targetPoint: PointF? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { !it }) {
            Toast.makeText(this, "需要相机权限", Toast.LENGTH_SHORT).show()
        } else {
            startCamera()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        checkPermissionAndStartCamera()
        binding.btnCapture.setOnClickListener { takePhoto() }
        binding.mapActions.visibility = View.GONE
        binding.btnRetakePhoto.setOnClickListener { backToCamera() }
        binding.btnRemarkRuler.setOnClickListener { remarkRuler() }
        binding.btnRemarkMyPoint.setOnClickListener { remarkMyPoint() }
        binding.btnRemarkTarget.setOnClickListener { remarkTarget() }
        setupZoomableMapCallbacks()
    }

    private fun setupZoomableMapCallbacks() {
        binding.zoomableMap.onRulerPointSelected = { point, index ->
            onRulerPointSelected(point, index)
        }
        binding.zoomableMap.onMyPointSelected = { point ->
            myPoint = point
            binding.zoomableMap.myPoint = point
            binding.statusText.text = getString(R.string.tap_target_point)
            binding.zoomableMap.tapMode = ZoomableMapView.TapMode.TARGET_POINT
        }
        binding.zoomableMap.onTargetPointSelected = { point ->
            targetPoint = point
            binding.zoomableMap.targetPoint = point
            binding.zoomableMap.tapMode = ZoomableMapView.TapMode.TARGET_POINT
            binding.statusText.text = getString(R.string.tap_to_update_target)
            showDistance()
        }
    }

    private fun checkPermissionAndStartCamera() {
        val perms = arrayOf(Manifest.permission.CAMERA)
        if (perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) {
            startCamera()
        } else {
            permissionLauncher.launch(perms)
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            if (isDestroyed) return@addListener
            val provider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
            } catch (e: Exception) {
                Log.e(TAG, "Camera bind failed", e)
                Toast.makeText(this, "相机初始化失败", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun backToCamera() {
        binding.zoomableMap.visibility = View.GONE
        binding.mapActions.visibility = View.GONE
        binding.btnCapture.visibility = View.VISIBLE
        binding.zoomableMap.bitmap = null
        binding.zoomableMap.rulerPoint1 = null
        binding.zoomableMap.rulerPoint2 = null
        binding.zoomableMap.myPoint = null
        binding.zoomableMap.targetPoint = null
        binding.zoomableMap.tapMode = ZoomableMapView.TapMode.NONE
        binding.statusText.visibility = View.GONE
        binding.distanceText.visibility = View.GONE
        rulerPoint1 = null
        rulerPoint2 = null
        myPoint = null
        targetPoint = null
        scaleMeterPerPx = null
        binding.previewView.visibility = View.VISIBLE
        startCamera()
    }

    private fun takePhoto() {
        val cap = imageCapture ?: return
        val file = File(cacheDir, "map_${System.currentTimeMillis()}.jpg")
        val output = ImageCapture.OutputFileOptions.Builder(file).build()
        cap.takePicture(
            output,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    showPhotoAndStartManualFlow(file.absolutePath)
                }
                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Capture error", exception)
                    Toast.makeText(this@MainActivity, "拍照失败", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    /** 拍照后进入纯手动流程：标尺 → 我 → 目标点。识别模块接口保留，此处不调用。 */
    private fun showPhotoAndStartManualFlow(path: String) {
        binding.previewView.visibility = View.GONE
        binding.btnCapture.visibility = View.GONE
        binding.mapActions.visibility = View.VISIBLE
        binding.photoResult.visibility = View.GONE
        binding.overlay.visibility = View.GONE
        binding.zoomableMap.visibility = View.VISIBLE
        binding.statusText.visibility = View.VISIBLE
        binding.distanceText.visibility = View.GONE

        rulerPoint1 = null
        rulerPoint2 = null
        myPoint = null
        targetPoint = null
        scaleMeterPerPx = null
        binding.zoomableMap.rulerPoint1 = null
        binding.zoomableMap.rulerPoint2 = null
        binding.zoomableMap.myPoint = null
        binding.zoomableMap.targetPoint = null

        val bmp = loadBitmapWithCaptureOrientation(path) ?: return
        binding.zoomableMap.bitmap = bmp
        binding.statusText.text = getString(R.string.ruler_first)
        binding.zoomableMap.tapMode = ZoomableMapView.TapMode.RULER_FIRST
    }

    private fun onRulerPointSelected(point: PointF, index: Int) {
        if (index == 1) {
            rulerPoint1 = point
            binding.zoomableMap.rulerPoint1 = point
            binding.statusText.text = getString(R.string.ruler_second)
            binding.zoomableMap.tapMode = ZoomableMapView.TapMode.RULER_SECOND
        } else {
            rulerPoint2 = point
            binding.zoomableMap.rulerPoint2 = point
            val p1 = rulerPoint1
            if (p1 != null) {
                val dx = point.x - p1.x
                val dy = point.y - p1.y
                val distPx = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (distPx > 1f) {
                    scaleMeterPerPx = 100f / distPx
                    binding.statusText.text = getString(R.string.tap_my_point)
                    binding.zoomableMap.tapMode = ZoomableMapView.TapMode.MY_POINT
                } else {
                    Toast.makeText(this, "标尺太短，请重新选择 100m 两端", Toast.LENGTH_SHORT).show()
                    rulerPoint1 = null
                    rulerPoint2 = null
                    binding.zoomableMap.rulerPoint1 = null
                    binding.zoomableMap.rulerPoint2 = null
                    binding.statusText.text = getString(R.string.ruler_first)
                    binding.zoomableMap.tapMode = ZoomableMapView.TapMode.RULER_FIRST
                }
            } else {
                rulerPoint1 = point
                binding.zoomableMap.rulerPoint1 = point
                binding.statusText.text = getString(R.string.ruler_second)
                binding.zoomableMap.tapMode = ZoomableMapView.TapMode.RULER_SECOND
            }
        }
    }

    private fun showDistance() {
        val my = myPoint ?: return
        val target = targetPoint ?: return
        val scale = scaleMeterPerPx
        if (scale == null) {
            Toast.makeText(this, "请先选择 100m 标尺两端", Toast.LENGTH_SHORT).show()
            return
        }
        val distance = MapAnalyzer.distanceMeters(
            my.x, my.y, target.x, target.y, scale
        )
        binding.distanceText.visibility = View.VISIBLE
        binding.distanceText.text = getString(R.string.distance_format, distance)
    }

    /** 重新标记标尺：清空标尺、我的点、目标点与比例尺，从标尺第一步开始 */
    private fun remarkRuler() {
        rulerPoint1 = null
        rulerPoint2 = null
        myPoint = null
        targetPoint = null
        scaleMeterPerPx = null
        binding.zoomableMap.rulerPoint1 = null
        binding.zoomableMap.rulerPoint2 = null
        binding.zoomableMap.myPoint = null
        binding.zoomableMap.targetPoint = null
        binding.statusText.text = getString(R.string.ruler_first)
        binding.zoomableMap.tapMode = ZoomableMapView.TapMode.RULER_FIRST
        binding.distanceText.visibility = View.GONE
    }

    /** 重新标记我的点：清空我的点与目标点，进入点选「我」 */
    private fun remarkMyPoint() {
        if (scaleMeterPerPx == null) {
            Toast.makeText(this, "请先完成 100m 标尺", Toast.LENGTH_SHORT).show()
            return
        }
        myPoint = null
        targetPoint = null
        binding.zoomableMap.myPoint = null
        binding.zoomableMap.targetPoint = null
        binding.statusText.text = getString(R.string.tap_my_point)
        binding.zoomableMap.tapMode = ZoomableMapView.TapMode.MY_POINT
        binding.distanceText.visibility = View.GONE
    }

    /** 重新标记目标点：仅清空目标点，进入点选目标点 */
    private fun remarkTarget() {
        if (myPoint == null) {
            Toast.makeText(this, "请先标记「我」的位置", Toast.LENGTH_SHORT).show()
            return
        }
        targetPoint = null
        binding.zoomableMap.targetPoint = null
        binding.statusText.text = getString(R.string.tap_target_point)
        binding.zoomableMap.tapMode = ZoomableMapView.TapMode.TARGET_POINT
        binding.distanceText.visibility = View.GONE
    }

    /**
     * 加载图片并保持拍照时的朝向：根据 EXIF 方向纠正，不额外旋转。
     */
    private fun loadBitmapWithCaptureOrientation(path: String): Bitmap? {
        val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
        val exif = try { ExifInterface(path) } catch (_: Exception) { return bmp }
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bmp
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(
            bmp, 0, 0, bmp.width, bmp.height, matrix, true
        ).also { if (it != bmp) bmp.recycle() }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
