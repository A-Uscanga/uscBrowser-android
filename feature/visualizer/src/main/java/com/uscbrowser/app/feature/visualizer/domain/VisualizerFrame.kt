package com.uscbrowser.app.feature.visualizer.domain

/** One rendered spectrum tick — bars/peaks are normalized 0f..1f, same as the desktop panel. */
data class VisualizerFrame(
    val bars: FloatArray,
    val peaks: FloatArray,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}
