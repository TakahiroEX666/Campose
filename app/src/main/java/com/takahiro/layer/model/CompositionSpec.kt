package com.takahiro.layer.model

enum class GuideMode(val label: String) {
    PORTRAIT_80_20("ถ่ายคน (80/20)"),
    LANDSCAPE_70_30("ถ่ายวิว (70/30)")
}

data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0.01f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.01f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class CompositionSpec(
    val mode: GuideMode = GuideMode.PORTRAIT_80_20,
    val targetSubjectBox: NormalizedBox = NormalizedBox(
        left = 0.08f,
        top = 0.26f,
        right = 0.35f,
        bottom = 0.86f
    ),
    val targetHorizonY: Float = 0.30f,
    val rollToleranceDeg: Float = 3.0f
)

data class LiveSubjectMetrics(
    val detected: Boolean = false,
    val box: NormalizedBox? = null,
    val shoulderSpanNorm: Float = 0f,
    val torsoHeightNorm: Float = 0f
)