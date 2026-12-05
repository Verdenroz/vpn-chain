package com.verdenroz.vpnchain.core.common.tray

import java.awt.image.BufferedImage

/** A StatusNotifierItem icon: ARGB32 bytes in network order, row-major. */
class IconPixmap(val width: Int, val height: Int, val argb: ByteArray) {
    init {
        require(argb.size == width * height * 4) { "pixmap ${width}x$height needs ${width * height * 4} bytes, got ${argb.size}" }
    }

    override fun equals(other: Any?) =
        other is IconPixmap && width == other.width && height == other.height && argb.contentEquals(other.argb)

    override fun hashCode() = 31 * (31 * width + height) + argb.contentHashCode()
}

internal fun argbToNetworkOrder(pixels: IntArray): ByteArray {
    val out = ByteArray(pixels.size * 4)
    pixels.forEachIndexed { i, p ->
        out[i * 4] = (p ushr 24).toByte()
        out[i * 4 + 1] = (p ushr 16).toByte()
        out[i * 4 + 2] = (p ushr 8).toByte()
        out[i * 4 + 3] = p.toByte()
    }
    return out
}

fun BufferedImage.toPixmap(): IconPixmap {
    val pixels = getRGB(0, 0, width, height, null, 0, width)
    return IconPixmap(width, height, argbToNetworkOrder(pixels))
}
