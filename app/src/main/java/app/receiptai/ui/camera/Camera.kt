package app.receiptai.ui.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Size
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.receiptai.R
import app.receiptai.databinding.ActivityCameraBinding
import app.receiptai.ui.ReceiptFiles
import java.io.File
import kotlinx.coroutines.launch

/**
 * CONTRACT: in-app receipt scanner. Launch with `registerForActivityResult(ScanReceipt())`.
 * Result: a JPEG in filesDir/photos (the caller owns it), or null if the user backed out.
 */
class ScanReceipt : ActivityResultContract<Unit, File?>() {
    override fun createIntent(context: Context, input: Unit) = Intent(context, CameraActivity::class.java)

    override fun parseResult(resultCode: Int, intent: Intent?): File? =
        intent?.getStringExtra(CameraActivity.EXTRA_PHOTO_PATH)
            ?.takeIf { resultCode == Activity.RESULT_OK }?.let(::File)?.takeIf { it.length() > 0 }
}

class CameraActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PHOTO_PATH = "photo_path"
        private const val SAVED_PHOTO = "confirmed_photo"
        private const val CAMERA_REQUEST_PENDING = "camera_request_pending"
    }

    private lateinit var binding: ActivityCameraBinding
    private val cameraExecutor by lazy { ContextCompat.getMainExecutor(this) }
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var capture: ImageCapture? = null
    private var writing: File? = null
    private var photo: File? = null
    private var requestPending = false
    private var flash = ImageCapture.FLASH_MODE_OFF
    private var rotation = Surface.ROTATION_0
    private val orientation by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                rotation = when (degrees) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    ORIENTATION_UNKNOWN -> return
                    else -> Surface.ROTATION_0
                }
                capture?.targetRotation = rotation
            }
        }
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requestPending = false
        if (granted) startCamera()
        else if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) showRationale()
        else showSettings()
    }
    private val settings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        requestPending = false
        if (hasPermission()) startCamera() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        window.navigationBarColor = Color.BLACK
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.isAppearanceLightNavigationBars = false
        insets.hide(WindowInsetsCompat.Type.statusBars())

        binding = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setResult(Activity.RESULT_CANCELED)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })

        binding.cameraClose.setOnClickListener { finish() }
        binding.cameraShutter.setOnClickListener { takePhoto() }
        binding.cameraFlash.setOnClickListener { cycleFlash() }
        binding.cameraRetake.setOnClickListener { retake() }
        binding.cameraUse.setOnClickListener {
            val chosen = photo ?: return@setOnClickListener
            photo = null
            setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_PHOTO_PATH, chosen.absolutePath))
            finish()
        }
        binding.cameraPreview.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                view.performClick()
                focus(event.x, event.y)
            }
            true
        }

        val restored = savedInstanceState?.getString(SAVED_PHOTO)?.let(::File)?.takeIf { it.length() > 0 }
        requestPending = savedInstanceState?.getBoolean(CAMERA_REQUEST_PENDING) == true
        if (restored != null) showPhoto(restored) else if (!requestPending) requestCamera()
    }

    override fun onStart() {
        super.onStart()
        if (orientation.canDetectOrientation()) orientation.enable()
    }

    override fun onStop() {
        orientation.disable()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        photo?.let { outState.putString(SAVED_PHOTO, it.absolutePath) }
        outState.putBoolean(CAMERA_REQUEST_PENDING, requestPending)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        releaseCamera()
        writing?.delete()
        writing = null
        if (isFinishing) photo?.delete() // kept when the system destroys us: onSaveInstanceState restores it
        super.onDestroy()
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun requestCamera() {
        val pm = packageManager
        val hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA) || pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        when {
            !hasCamera -> noCamera()
            hasPermission() -> startCamera()
            ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA) -> showRationale()
            else -> launchPermission()
        }
    }

    private fun showRationale() {
        permissionDialog(R.string.camera_permission_rationale, R.string.camera_allow, ::launchPermission)
    }

    private fun launchPermission() {
        requestPending = true
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun showSettings() {
        permissionDialog(R.string.camera_permission_settings, R.string.camera_open_settings) {
            requestPending = true
            settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    private fun permissionDialog(message: Int, action: Int, open: () -> Unit) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(R.string.camera_permission_title)
            .setMessage(message)
            .setPositiveButton(action) { _, _ -> open() }
            .setNegativeButton(R.string.camera_cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun startCamera() {
        if (isFinishing || isDestroyed || capture != null) return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isFinishing || isDestroyed || capture != null) return@addListener
            try {
                val cameraProvider = future.get()
                val selector = when {
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> return@addListener noCamera()
                }
                val livePreview = Preview.Builder().build().apply {
                    setSurfaceProvider(binding.cameraPreview.surfaceProvider)
                }
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(rotation)
                    .setResolutionSelector(ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(2560, 1920), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER))
                        .setResolutionFilter { sizes, _ ->
                            sizes.filter { maxOf(it.width, it.height) <= 2560 && minOf(it.width, it.height) <= 1920 }
                        }
                        .build())
                    .build()
                val bound = cameraProvider.bindToLifecycle(this, selector, livePreview, imageCapture)
                provider = cameraProvider
                camera = bound
                preview = livePreview
                capture = imageCapture
                binding.cameraFlash.isVisible = bound.cameraInfo.hasFlashUnit()
                updateFlash()
                binding.cameraShutter.isEnabled = true
            } catch (_: Exception) {
                noCamera()
            }
        }, cameraExecutor)
    }

    private fun releaseCamera() {
        val oldCapture = capture
        val oldPreview = preview
        capture = null
        preview = null
        camera = null
        if (oldCapture != null && oldPreview != null) provider?.unbind(oldPreview, oldCapture)
    }

    private fun noCamera() {
        Toast.makeText(this, R.string.camera_unavailable, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun focus(x: Float, y: Float) {
        val bound = camera ?: return
        val point = binding.cameraPreview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE).build()
        if (bound.cameraInfo.isFocusMeteringSupported(action)) {
            bound.cameraControl.startFocusAndMetering(action)
            binding.cameraFrame.showFocus(x, y)
        }
    }

    private fun cycleFlash() {
        if (camera?.cameraInfo?.hasFlashUnit() != true) return
        flash = when (flash) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
        updateFlash()
    }

    private fun updateFlash() {
        capture?.flashMode = if (camera?.cameraInfo?.hasFlashUnit() == true) flash else ImageCapture.FLASH_MODE_OFF
        val label = when (flash) {
            ImageCapture.FLASH_MODE_ON -> R.string.camera_flash_on
            ImageCapture.FLASH_MODE_AUTO -> R.string.camera_flash_auto
            else -> R.string.camera_flash_off
        }
        binding.cameraFlash.setText(label)
        binding.cameraFlash.contentDescription = getString(R.string.camera_flash_state, getString(label))
    }

    private fun takePhoto() {
        val imageCapture = capture ?: return
        if (writing != null) return
        val destination = try {
            val directory = File(filesDir, "photos").apply { mkdirs() }
            File(directory, "scan_${System.currentTimeMillis()}.jpg").takeIf { it.createNewFile() }
        } catch (_: Exception) {
            null
        }
        if (destination == null) {
            captureFailed()
            return
        }
        writing = destination
        binding.cameraShutter.isEnabled = false
        binding.cameraFlash.isEnabled = false
        imageCapture.takePicture(ImageCapture.OutputFileOptions.Builder(destination).build(), cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    writing = null
                    if (isDestroyed || isFinishing) destination.delete()
                    else showPhoto(destination)
                }

                override fun onError(exception: ImageCaptureException) {
                    writing = null
                    destination.delete()
                    if (!isDestroyed && !isFinishing) captureFailed()
                }
            },
        )
    }

    private fun captureFailed() {
        Toast.makeText(this, R.string.camera_capture_failed, Toast.LENGTH_SHORT).show()
        binding.cameraShutter.isEnabled = capture != null
        binding.cameraFlash.isEnabled = true
    }

    private fun showPhoto(file: File) {
        photo = file
        binding.cameraUse.isEnabled = false
        binding.cameraLive.isVisible = false
        binding.cameraConfirmation.isVisible = true
        releaseCamera()
        lifecycleScope.launch {
            val bitmap = ReceiptFiles.loadPreviewBitmap(this@CameraActivity, Uri.fromFile(file).toString(), maxSide = 768)
            if (photo != file || isFinishing) return@launch
            if (bitmap == null) {
                captureFailed()
                retake()
                return@launch
            }
            binding.cameraPhoto.setImageBitmap(bitmap)
            binding.cameraUse.isEnabled = true
        }
    }

    private fun retake() {
        photo?.delete()
        photo = null
        binding.cameraPhoto.setImageDrawable(null)
        binding.cameraConfirmation.isVisible = false
        binding.cameraLive.isVisible = true
        binding.cameraFlash.isEnabled = true
        requestCamera()
    }
}
