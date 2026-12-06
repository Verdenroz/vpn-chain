package com.verdenroz.vpnchain.desktop

import androidx.compose.ui.graphics.toArgb
import com.verdenroz.vpnchain.core.model.TunnelState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrayLampPixmapTest {

    @Test
    fun `the centre pixel is the lamp colour and the corners are transparent`() {
        TunnelState.entries.forEach { state ->
            val image = TrayLamp(state).toBufferedImage(32)

            val expected = state.lampColor().toArgb()
            val centre = image.getRGB(16, 16)
            listOf(24, 16, 8, 0).forEach { shift ->
                val delta = abs(((expected ushr shift) and 0xFF) - ((centre ushr shift) and 0xFF))
                assertTrue(delta <= 1, "centre of $state: ${expected.toUInt().toString(16)} vs ${centre.toUInt().toString(16)}")
            }
            listOf(0 to 0, 31 to 0, 0 to 31, 31 to 31).forEach { (x, y) ->
                assertEquals(0, image.getRGB(x, y) ushr 24, "corner $x,$y of $state")
            }
        }
    }
}
