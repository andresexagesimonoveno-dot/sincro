package com.nexo.agent.agent

object ImageMath {
    /** Ancho del bitmap con padding según rowStride y pixelStride. */
    fun paddedWidth(width: Int, pixelStride: Int, rowStride: Int): Int {
        val rowPadding = rowStride - pixelStride * width
        return width + rowPadding / pixelStride
    }

    fun hasPadding(width: Int, pixelStride: Int, rowStride: Int): Boolean =
        rowStride != pixelStride * width
}
