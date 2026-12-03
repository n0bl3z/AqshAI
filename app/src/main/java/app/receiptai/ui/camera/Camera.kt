package app.receiptai.ui.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Size
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.receiptai.R
import app.receiptai.ui.theme.ReceiptAITheme
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.delay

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

class CameraActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PHOTO_PATH = "photo_path"
        private const val SAVED_PHOTO = "confirmed_photo"
        private const val CAMERA_REQUEST_PENDING = "camera_request_pending"
    }

    private lateinit var previewView: PreviewView
    private var cameraReady by mutableStateOf(false)
    private var flashAvailable by mutableStateOf(false)
    private var photoReady by mutableStateOf(false)
    private var permissionPrompt by mutableStateOf<PermissionPrompt?>(null)
    private var focusPoint by mutableStateOf<Offset?>(null)
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var capture: ImageCapture? = null
    private var writing by mutableStateOf<File?>(null)
    private var photo by mutableStateOf<File?>(null)
    private var requestPending = false
    private var flash by mutableStateOf(ImageCapture.FLASH_MODE_OFF)
    private var rotation: Int? = null
    private val orientation by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                val target = when (degrees) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    ORIENTATION_UNKNOWN -> return
                    else -> Surface.ROTATION_0
                }
                rotation = target
                capture?.targetRotation = target
            }
        }
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requestPending = false
        if (granted) startCamera()
        else if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) showRationale()
        else showSettings()
    }
    private val settings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        requestPending = false
        if (hasPermission()) startCamera() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.statusBars())
        setResult(Activity.RESULT_CANCELED)

        previewView = PreviewView(this).apply {
            setOnTouchListener { view, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    view.performClick()
                    focus(event.x, event.y)
                }
                true
            }
        }
        setContent {
            ReceiptAITheme(darkTheme = true) {
                CameraScreen()
            }
        }

        val restored = savedInstanceState?.getString(SAVED_PHOTO)?.let(::File)?.takeIf { it.length() > 0 }
        requestPending = savedInstanceState?.getBoolean(CAMERA_REQUEST_PENDING) == true
        if (restored != null) photo = restored else if (!requestPending) requestCamera()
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
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun requestCamera() {
        val pm = packageManager
        val hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA) || pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        when {
            !hasCamera -> noCamera()
            hasPermission() -> startCamera()
            shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> showRationale()
            else -> launchPermission()
        }
    }

    private enum class PermissionPrompt { RATIONALE, SETTINGS }

    private fun showRationale() {
        permissionPrompt = PermissionPrompt.RATIONALE
    }

    private fun launchPermission() {
        requestPending = true
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun showSettings() {
        permissionPrompt = PermissionPrompt.SETTINGS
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
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(rotation ?: previewView.display?.rotation ?: Surface.ROTATION_0)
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
                flashAvailable = bound.cameraInfo.hasFlashUnit()
                updateFlash()
                cameraReady = true
            } catch (_: Exception) {
                noCamera()
            }
        }, mainExecutor)
    }

    private fun releaseCamera() {
        val oldCapture = capture
        val oldPreview = preview
        capture = null
        preview = null
        camera = null
        cameraReady = false
        if (oldCapture != null && oldPreview != null) provider?.unbind(oldPreview, oldCapture)
    }

    private fun noCamera() {
        Toast.makeText(this, R.string.camera_unavailable, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun focus(x: Float, y: Float) {
        val bound = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE).build()
        if (bound.cameraInfo.isFocusMeteringSupported(action)) {
            bound.cameraControl.startFocusAndMetering(action)
            focusPoint = Offset(x, y)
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
        capture?.flashMode = if (flashAvailable) flash else ImageCapture.FLASH_MODE_OFF
    }

    private fun takePhoto() {
        val imageCapture = capture ?: return
        if (writing != null) return
        val destination = runCatching { newScanFile(this) }.getOrElse {
            captureFailed()
            return
        }
        writing = destination
        imageCapture.takePicture(ImageCapture.OutputFileOptions.Builder(destination).build(), mainExecutor,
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
    }

    private fun showPhoto(file: File) {
        photoReady = false
        photo = file
        focusPoint = null
        releaseCamera()
    }

    private fun retake() {
        photo?.delete()
        photo = null
        photoReady = false
        requestCamera()
    }

    private fun usePhoto() {
        val chosen = photo ?: return
        photo = null
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_PHOTO_PATH, chosen.absolutePath))
        finish()
    }

    @Composable
    private fun CameraScreen() {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val captured = photo
            if (captured == null) LiveCamera()
            else Column(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = captured,
                    contentDescription = stringResource(R.string.camera_photo_preview),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentScale = ContentScale.Fit,
                    onSuccess = { if (photo == captured) photoReady = true },
                    onError = {
                        if (photo == captured) {
                            captureFailed()
                            retake()
                        }
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = ::retake, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.camera_retake))
                    }
                    Button(onClick = ::usePhoto, enabled = photoReady, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.camera_use))
                    }
                }
            }
            val prompt = permissionPrompt
            if (prompt != null) {
                val explain = prompt == PermissionPrompt.RATIONALE
                AlertDialog(
                    onDismissRequest = ::finish,
                    title = { Text(stringResource(R.string.camera_permission_title)) },
                    text = { Text(stringResource(if (explain) R.string.camera_permission_rationale else R.string.camera_permission_settings)) },
                    dismissButton = {
                        TextButton(onClick = ::finish) { Text(stringResource(R.string.camera_cancel)) }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            permissionPrompt = null
                            if (explain) launchPermission() else {
                                requestPending = true
                                settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                            }
                        }) {
                            Text(stringResource(if (explain) R.string.camera_allow else R.string.camera_open_settings))
                        }
                    },
                )
            }
        }
    }

    @Composable
    private fun LiveCamera() {
        val point = focusPoint
        LaunchedEffect(point) {
            if (point != null) {
                delay(900)
                focusPoint = null
            }
        }
        Box(Modifier.fillMaxSize()) {
            // Retake re-enters composition with the same PreviewView; it must leave its old holder first.
            AndroidView(factory = { (previewView.parent as? ViewGroup)?.removeView(previewView); previewView }, modifier = Modifier.fillMaxSize())
            ReceiptFrame(point)
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = ::finish) {
                    Icon(painterResource(R.drawable.camera_close), stringResource(R.string.camera_close), tint = Color.White)
                }
                if (flashAvailable) {
                    val label = when (flash) {
                        ImageCapture.FLASH_MODE_ON -> R.string.camera_flash_on
                        ImageCapture.FLASH_MODE_AUTO -> R.string.camera_flash_auto
                        else -> R.string.camera_flash_off
                    }
                    Button(onClick = ::cycleFlash, enabled = writing == null && cameraReady) {
                        Icon(painterResource(R.drawable.camera_flash), null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.camera_flash_state, stringResource(label)), Modifier.padding(start = 6.dp))
                    }
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.camera_hint), color = Color.White)
                val enabled = cameraReady && writing == null
                val shutterColor = if (enabled) Color.White else Color.Gray
                val shutterLabel = stringResource(R.string.camera_take_photo)
                Box(
                    Modifier.size(72.dp).border(2.dp, shutterColor, CircleShape)
                        .semantics { contentDescription = shutterLabel }
                        .clickable(enabled = enabled, role = Role.Button, onClick = ::takePhoto)
                        .padding(6.dp).background(shutterColor, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun ReceiptFrame(focus: Offset?) {
    val nav = WindowInsets.navigationBars
    Canvas(Modifier.fillMaxSize()) {
        val available = (size.height - 76.dp.toPx() - 156.dp.toPx() - nav.getBottom(this)).coerceAtLeast(0f)
        val height = minOf(available, size.width * 1.18f)
        val width = minOf(size.width * 0.76f, height * 0.68f)
        val topLeft = Offset((size.width - width) / 2, 76.dp.toPx() + (available - height) / 2)
        val frameSize = ComposeSize(width, height)
        val corner = CornerRadius(16.dp.toPx())
        val mask = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(Rect(topLeft, frameSize), corner))
        }
        drawPath(mask, Color(0x88000000))
        drawRoundRect(Color.White, topLeft, frameSize, corner, style = Stroke(2.dp.toPx()))
        if (focus != null) drawCircle(Color.White, 20.dp.toPx(), focus, style = Stroke(2.dp.toPx()))
    }
}
