package com.takahiro.layer.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.takahiro.layer.model.NormalizedBox
import kotlinx.coroutines.tasks.await
import java.nio.FloatBuffer

class RefSubjectAnalyzer(private val context: Context) {

    private val segmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        SubjectSegmentation.getClient(options)
    }

    suspend fun extractSubjectBox(uri: Uri): NormalizedBox? {
        val bitmap = loadBitmap(uri) ?: return null
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val result = segmenter.process(inputImage).await()
        val mask: FloatBuffer = result.foregroundConfidenceMask ?: return null

        val width = inputImage.width
        val height = inputImage.height
        if (width <= 0 || height <= 0 || mask.capacity() < width * height) return null

        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1
        var activePixels = 0

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val conf = mask.get(rowOffset + x)
                if (conf >= 0.5f) {
                    activePixels++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val minActivePixels = ((width.toLong() * height.toLong()) * 0.03f).toInt()
        if (activePixels < minActivePixels || maxX <= minX || maxY <= minY) {
            return null
        }

        return NormalizedBox(
            left = (minX.toFloat() / width).coerceIn(0f, 1f),
            top = (minY.toFloat() / height).coerceIn(0f, 1f),
            right = (maxX.toFloat() / width).coerceIn(0f, 1f),
            bottom = (maxY.toFloat() / height).coerceIn(0f, 1f)
        )
    }

    private fun loadBitmap(uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun close() {
        segmenter.close()
    }
}