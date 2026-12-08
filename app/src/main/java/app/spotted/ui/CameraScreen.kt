package app.spotted.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.spotted.AppViewModel
import app.spotted.Screen
import java.util.concurrent.Executors

@Composable
fun CameraScreen(vm: AppViewModel, product: Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.scanUri(it) } }
    val live by vm.live.collectAsState()
    val busy by vm.busy.collectAsState()
    // About 5 MP is plenty for receipt text and keeps the bitmap small enough to read quickly on the phone.
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(
                androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        androidx.camera.core.resolutionselector.ResolutionStrategy(
                            android.util.Size(1920, 2560),
                            androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        )
                    ).build()
            )
            .build()
    }
    val executor = remember { Executors.newSingleThreadExecutor() }

    LaunchedEffect(Unit) { if (!granted) askCamera.launch(Manifest.permission.CAMERA) }
    DisposableEffect(product) { vm.clearLive(); onDispose { vm.clearLive() } }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    // Bind the camera once per mode: preview plus either still capture (receipts) or live analysis (products).
    DisposableEffect(granted, product) {
        val future = ProcessCameraProvider.getInstance(context)
        if (granted) future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            try {
                provider.unbindAll()
                if (product) {
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(
                            androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    androidx.camera.core.resolutionselector.ResolutionStrategy(
                                        android.util.Size(1280, 960),
                                        androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                    )
                                ).build()
                        )
                        .build()
                    analysis.setAnalyzer(executor) { proxy: ImageProxy ->
                        if (vm.wantsFrame()) {
                            val bmp = runCatching { proxy.toBitmap() }.getOrNull()
                            val rot = proxy.imageInfo.rotationDegrees
                            proxy.close()
                            if (bmp != null) vm.analyzeFrame(bmp, rot)
                        } else proxy.close()
                    }
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } else {
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }
            } catch (e: Exception) {
                Log.w("Spotted", "camera bind", e)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { if (future.isDone) runCatching { future.get().unbindAll() } }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            if (!product) ReceiptGuide()
        } else {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Spotted needs the camera to read receipts.", style = Type.Heading, color = Ink.Paper)
                Spacer(Modifier.height(8.dp))
                Text("Or pick a photo of one from your gallery.", style = Type.Body, color = Ink.Paper.copy(alpha = 0.7f))
                Spacer(Modifier.height(16.dp))
                InkButton("Allow camera", { askCamera.launch(Manifest.permission.CAMERA) }, light = true)
            }
        }

        // Top: close and mode.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                    .clickable(role = Role.Button) { vm.back() }.semantics { contentDescription = "Close camera" },
                contentAlignment = Alignment.Center,
            ) { Text("✕", color = Color.White, style = Type.BodyStrong) }
            Spacer(Modifier.weight(1f))
            Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(4.dp)) {
                ModeTab("Receipt", !product) { if (product) vm.replace(Screen.Camera(false)) }
                ModeTab("Product", product) { if (!product) vm.replace(Screen.Camera(true)) }
            }
        }

        // Bottom controls.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (product) {
                val spot = live
                if (spot != null) {
                    val market by vm.market.collectAsState()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.Paper)
                            .clickable(role = Role.Button) { vm.saveLive() }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Logo(spot.company, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(spot.source, style = Type.Small, color = Ink.Faded)
                            Text("${spot.company.short} · ${spot.company.sym}", style = Type.BodyStrong, modifier = Modifier.marker())
                            Row {
                                Text(price(market.price(spot.company.t)) + " ", style = Type.Small)
                                Delta(market.c[spot.company.t]?.ch)
                                Text("  · CoinGecko", style = Type.Small, color = Ink.Faded)
                            }
                        }
                        Text("Spot it", style = Type.BodyStrong)
                    }
                } else Hint("Point at a brand on a label, or at a barcode")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InkButton("From photo", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, light = true)
                }
            } else {
                Hint("Fit the whole receipt, from the store name to the total")
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        SmallAction("Photos") { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    }
                    Box(
                        Modifier.size(78.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)).padding(6.dp)
                            .clip(CircleShape).background(Color.White)
                            .clickable(enabled = granted && busy == null, role = Role.Button) {
                                capture.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val bmp = runCatching { image.toBitmap() }.getOrNull()
                                        val rot = image.imageInfo.rotationDegrees
                                        image.close()
                                        if (bmp != null) vm.scanBitmap(bmp, rot) else vm.toast("Couldn't take the photo")
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        vm.toast("Couldn't take the photo: ${exception.message}")
                                    }
                                })
                            }
                            .semantics { contentDescription = "Take photo of receipt" },
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        SmallAction("Sample") { vm.trySample(SAMPLES[vm.store.scans.value.count { it.sample } % SAMPLES.size]) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(18.dp)).background(if (selected) Ink.Paper else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(label, style = Type.Small, color = if (selected) Ink.Ink else Color.White) }
}

@Composable
private fun Hint(text: String) {
    Text(
        text, style = Type.Small, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Text(
        label, style = Type.Small, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** A tall frame the shape of a receipt, with highlighter-yellow corners. */
@Composable
private fun ReceiptGuide() {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * 0.72f
        val h = size.height * 0.62f
        val left = (size.width - w) / 2
        val top = size.height * 0.15f
        drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(left, top), Size(w, h), CornerRadius(14f, 14f), style = Stroke(2f))
        val l = 36.dp.toPx(); val sw = 5.dp.toPx()
        val c = Ink.Marker
        drawLine(c, Offset(left, top), Offset(left + l, top), sw); drawLine(c, Offset(left, top), Offset(left, top + l), sw)
        drawLine(c, Offset(left + w, top), Offset(left + w - l, top), sw); drawLine(c, Offset(left + w, top), Offset(left + w, top + l), sw)
        drawLine(c, Offset(left, top + h), Offset(left + l, top + h), sw); drawLine(c, Offset(left, top + h), Offset(left, top + h - l), sw)
        drawLine(c, Offset(left + w, top + h), Offset(left + w - l, top + h), sw); drawLine(c, Offset(left + w, top + h), Offset(left + w, top + h - l), sw)
    }
}
