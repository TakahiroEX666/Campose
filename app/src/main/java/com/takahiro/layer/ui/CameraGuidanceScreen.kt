package com.takahiro.layer.ui

import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.takahiro.layer.model.CompositionSpec
import com.takahiro.layer.model.GuideMode
import com.takahiro.layer.model.LiveSubjectMetrics
import com.takahiro.layer.sensor.OrientationTracker
import com.takahiro.layer.vision.LivePoseAnalyzer
import com.takahiro.layer.vision.RefSubjectAnalyzer
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraGuidanceScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val tracker = remember { OrientationTracker(context) }
    val attitude by tracker.attitude.collectAsStateWithLifecycle()

    val refAnalyzer = remember { RefSubjectAnalyzer(context) }
    var liveSubject by remember { mutableStateOf(LiveSubjectMetrics()) }

    val poseAnalyzer = remember {
        LivePoseAnalyzer(minIntervalMs = 120L) { metrics ->
            liveSubject = metrics
        }
    }

    DisposableEffect(Unit) {
        tracker.start()
        onDispose {
            tracker.stop()
            refAnalyzer.close()
            poseAnalyzer.close()
        }
    }

    var spec by remember { mutableStateOf(CompositionSpec()) }
    var refImageUri by remember { mutableStateOf<Uri?>(null) }
    var refAlpha by remember { mutableFloatStateOf(0.32f) }
    var isMirrored by remember { mutableStateOf(false) }

    LaunchedEffect(refImageUri) {
        val uri = refImageUri ?: return@LaunchedEffect
        val detectedBox = refAnalyzer.extractSubjectBox(uri)
        if (detectedBox != null) {
            spec = spec.copy(
                mode = GuideMode.PORTRAIT_80_20,
                targetSubjectBox = detectedBox
            )
        }
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            refImageUri = uri
        }
    }

    val subjectBox = liveSubject.box
    val targetBox = spec.targetSubjectBox
    val isLevel = abs(attitude.rollDeg) <= spec.rollToleranceDeg

    val isSubjectAligned = spec.mode == GuideMode.PORTRAIT_80_20 &&
        liveSubject.detected &&
        subjectBox != null &&
        abs(subjectBox.centerX - targetBox.centerX) <= 0.08f &&
        (subjectBox.height / targetBox.height) in 0.78f..1.22f

    val isReady = isLevel && (spec.mode == GuideMode.LANDSCAPE_70_30 || isSubjectAligned)
    val statusColor = if (isReady) Color(0xFF34D399) else Color(0xFFFACC15)

    val cueText = when {
        attitude.rollDeg > spec.rollToleranceDeg ->
            "เอียงซ้ายอีก ${abs(attitude.rollDeg).roundToInt()}°"
        attitude.rollDeg < -spec.rollToleranceDeg ->
            "เอียงขวาอีก ${abs(attitude.rollDeg).roundToInt()}°"
        spec.mode == GuideMode.PORTRAIT_80_20 && liveSubject.detected && subjectBox != null -> {
            val dx = subjectBox.centerX - targetBox.centerX
            val heightRatio = subjectBox.height / targetBox.height
            when {
                dx > 0.08f -> "ขยับคน/กล้องไปทางซ้าย (หาสัดส่วน 80/20)"
                dx < -0.08f -> "ขยับคน/กล้องไปทางขวา"
                heightRatio > 1.22f -> "ถอยหลังอีกนิดให้ตัวสูงเท่ากรอบ Ref"
                heightRatio < 0.78f -> "ขยับเข้าใกล้อีกนิดให้ตัวเต็มกรอบ Ref"
                else -> "ตรงกรอบ Ref แล้ว • กดถ่ายได้เลย"
            }
        }
        spec.mode == GuideMode.PORTRAIT_80_20 ->
            "จัดคนให้อยู่ในกรอบซ้าย (80/20)"
        else ->
            "ระดับตรงแล้ว • วางเส้นขอบฟ้าตามเส้นไกด์ (70/30)"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live CameraX Preview + ImageAnalysis
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { analyzer ->
                            analyzer.setAnalyzer(ContextCompat.getMainExecutor(ctx), poseAnalyzer)
                        }
                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture,
                            imageAnalysis
                        )
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // 2. Pinterest Reference Ghost Overlay
        refImageUri?.let { uri ->
            AsyncImage(
                model = uri,
                contentDescription = "Pinterest Reference Overlay",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = refAlpha
                        scaleX = if (isMirrored) -1f else 1f
                    }
            )
        }

        // 3. Composition, Live Pose & Roll Level Canvas Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

            // Outer status border
            drawRoundRect(
                color = statusColor,
                topLeft = Offset(16f, 16f),
                size = Size(w - 32f, h - 32f),
                cornerRadius = CornerRadius(36f, 36f),
                style = Stroke(width = 6f)
            )

            // Rule of Thirds Grid
            for (i in 1..2) {
                drawLine(
                    color = Color.White.copy(alpha = 0.22f),
                    start = Offset(w * i / 3f, 0f),
                    end = Offset(w * i / 3f, h),
                    strokeWidth = 2f,
                    pathEffect = dash
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.22f),
                    start = Offset(0f, h * i / 3f),
                    end = Offset(w, h * i / 3f),
                    strokeWidth = 2f,
                    pathEffect = dash
                )
            }

            if (spec.mode == GuideMode.PORTRAIT_80_20) {
                // Target reference box (extracted from Ref or default)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(w * targetBox.left, h * targetBox.top),
                    size = Size(w * targetBox.width, h * targetBox.height),
                    cornerRadius = CornerRadius(24f, 24f),
                    style = Stroke(width = 4f, pathEffect = dash)
                )

                // Live detected subject box
                if (liveSubject.detected && subjectBox != null) {
                    val boxColor = if (isSubjectAligned) Color(0xFF34D399) else Color(0xFF38BDF8)
                    drawRoundRect(
                        color = boxColor,
                        topLeft = Offset(w * subjectBox.left, h * subjectBox.top),
                        size = Size(w * subjectBox.width, h * subjectBox.height),
                        cornerRadius = CornerRadius(20f, 20f),
                        style = Stroke(width = 4f)
                    )
                }
            } else {
                val horizonY = h * spec.targetHorizonY
                drawLine(
                    color = Color(0xFF38BDF8),
                    start = Offset(0f, horizonY),
                    end = Offset(w, horizonY),
                    strokeWidth = 5f,
                    pathEffect = dash
                )
            }

            // Center Roll Level Indicator
            val center = Offset(w / 2f, h - 250f)
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(center.x - 120f, center.y),
                end = Offset(center.x + 120f, center.y),
                strokeWidth = 3f,
                pathEffect = dash
            )
            rotate(degrees = -attitude.rollDeg, pivot = center) {
                drawLine(
                    color = statusColor,
                    start = Offset(center.x - 85f, center.y),
                    end = Offset(center.x + 85f, center.y),
                    strokeWidth = 6f
                )
            }
        }

        // 4. Top Guidance Pill & Mode Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xCC090D16))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = cueText,
                    color = statusColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC0F172A))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GuideMode.entries.forEach { mode ->
                    val selected = spec.mode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color(0xFF38BDF8) else Color.Transparent)
                            .clickable { spec = spec.copy(mode = mode) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color(0xFF090D16) else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 5. Bottom Controls (Pick Ref, Opacity, Mirror, Shutter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (refImageUri != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC0F172A))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("จาง Ref", color = Color.White, fontSize = 12.sp)
                    Slider(
                        value = refAlpha,
                        onValueChange = { refAlpha = it },
                        valueRange = 0.05f..0.75f,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { isMirrored = !isMirrored }) {
                        Text(
                            text = if (isMirrored) "กลับด้าน: เปิด" else "กลับด้าน",
                            color = Color(0xFF38BDF8),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xCC0F172A),
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = if (refImageUri == null) "เลือกรูป Ref" else "เปลี่ยน Ref",
                        fontSize = 12.sp
                    )
                }

                // Shutter Button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(4.dp, statusColor, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            val name = "LAYER_${System.currentTimeMillis()}.jpg"
                            val contentValues = ContentValues().apply {
                                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                            }
                            val outputOptions = ImageCapture.OutputFileOptions.Builder(
                                context.contentResolver,
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                contentValues
                            ).build()

                            imageCapture.takePicture(
                                outputOptions,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                        Toast.makeText(context, "บันทึกรูปเรียบร้อย", Toast.LENGTH_SHORT).show()
                                    }

                                    override fun onError(exc: ImageCaptureException) {
                                        Toast.makeText(context, "ถ่ายไม่สำเร็จ: ${exc.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                )

                Spacer(modifier = Modifier.width(84.dp))
            }
        }
    }
}