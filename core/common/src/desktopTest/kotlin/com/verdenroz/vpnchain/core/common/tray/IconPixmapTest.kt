package com.verdenroz.vpnchain.core.common.tray

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class IconPixmapTest {

    @Test
    fun `argb pixels become big endian bytes`() {
        val bytes = argbToNetworkOrder(intArrayOf(0x80FF0000.toInt(), 0xFF00FF00.toInt()))

        assertContentEquals(
            byteArrayOf(0x80.toByte(), 0xFF.toByte(), 0, 0, 0xFF.toByte(), 0, 0xFF.toByte(), 0),
            bytes,
        )
    }

    @Test
    fun `pixmap rejects a byte count that does not fill the square`() {
        assertFailsWith<IllegalArgumentException> { IconPixmap(2, 2, ByteArray(12)) }
    }
}
