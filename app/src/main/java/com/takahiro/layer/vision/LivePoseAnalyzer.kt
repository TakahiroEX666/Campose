package com.takahiro.layer.vision

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.takahiro.layer.model.LiveSubjectMetrics
import com.takahiro.layer.model.NormalizedBox
import kotlin.math.hypot

class LivePoseAnalyzer(
    private val minIntervalMs: Long = 120L,
    private val onMetricsUpdated: (LiveSubjectMetrics) -> Unit
) : ImageAnalysis.Analyzer {

    private val detector by lazy {
        val options = PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
        PoseDetection.getClient(options)
    }

    private var lastProcessedMs = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastProcessedMs < minIntervalMs) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        lastProcessedMs = now
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

        // Account for 90/270 degree rotation when normalizing coordinates
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val normW = if (rotated) imageProxy.height.toFloat() else imageProxy.width.toFloat()
        val normH = if (rotated) imageProxy.width.toFloat() else imageProxy.height.toFloat()

        detector.process(inputImage)
            .addOnSuccessListener { pose ->
                val landmarks = pose.allPoseLandmarks
                if (landmarks.isEmpty() || normW <= 0f || normH <= 0f) {
                    onMetricsUpdated(LiveSubjectMetrics(detected = false))
                } else {
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE

                    for (lm in landmarks) {
                        if (lm.inFrameLikelihood > 0.45f) {
                            val nx = (lm.position.x / normW).coerceIn(0f, 1f)
                            val ny = (lm.position.y / normH).coerceIn(0f, 1f)
                            if (nx < minX) minX = nx
                            if (ny < minY) minY = ny
                            if (nx > maxX) maxX = nx
                            if (ny > maxY) maxY = ny
                        }
                    }

                    val box = if (maxX > minX && maxY > minY) {
                        NormalizedBox(minX, minY, maxX, maxY)
                    } else null

                    val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)
                    val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)
                    val leftHip = pose.getPoseLandmark(PoseLandmark.LEFT_HIP)
                    val rightHip = pose.getPoseLandmark(PoseLandmark.RIGHT_HIP)

                    val shoulderSpan = if (leftShoulder != null && rightShoulder != null) {
                        hypot(
                            ((leftShoulder.position.x - rightShoulder.position.x) / normW).toDouble(),
                            ((leftShoulder.position.y - rightShoulder.position.y) / normH).toDouble()
                        ).toFloat()
                    } else 0f

                    val torsoHeight = if (leftShoulder != null && leftHip != null) {
                        hypot(
                            ((leftShoulder.position.x - leftHip.position.x) / normW).toDouble(),
                            ((leftShoulder.position.y - leftHip.position.y) / normH).toDouble()
                        ).toFloat()
                    } else 0f

                    onMetricsUpdated(
                        LiveSubjectMetrics(
                            detected = box != null,
                            box = box,
                            shoulderSpanNorm = shoulderSpan,
                            torsoHeightNorm = torsoHeight
                        )
                    )
                }
            }
            .addOnFailureListener {
                onMetricsUpdated(LiveSubjectMetrics(detected = false))
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun close() {
        detector.close()
    }
}