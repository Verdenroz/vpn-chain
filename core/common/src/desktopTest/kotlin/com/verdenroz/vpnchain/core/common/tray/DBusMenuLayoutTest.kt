package com.verdenroz.vpnchain.core.common.tray

import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Item
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Separator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class DBusMenuLayoutTest {

    private val clicks = mutableListOf<String>()

    private fun item(label: String, enabled: Boolean = true) = Item(label, enabled) { clicks += label }

    @Test
    fun `items get ids one to n in order under a submenu root`() {
        val layout = DBusMenuLayout(listOf(item("Open"), Separator, item("Quit")))

        assertEquals(listOf(1, 2, 3), layout.children.map { it.id })
        assertEquals("Open", layout.children[0].properties["label"])
        assertEquals("Quit", layout.children[2].properties["label"])
        assertEquals("submenu", layout.root.properties["children-display"])
        assertEquals(0, layout.root.id)
    }

    @Test
    fun `separator carries the separator type and no label`() {
        val node = DBusMenuLayout(listOf(Separator)).children.single()

        assertEquals("separator", node.properties["type"])
        assertNull(node.properties["label"])
    }

    @Test
    fun `enabled is only sent when false`() {
        val nodes = DBusMenuLayout(listOf(item("On"), item("Off", enabled = false))).children

        assertFalse("enabled" in nodes[0].properties)
        assertEquals(false, nodes[1].properties["enabled"])
    }

    @Test
    fun `clicked on k runs only k`() {
        val layout = DBusMenuLayout(listOf(item("a"), item("b"), item("c")))

        layout.dispatch(2, "clicked")

        assertEquals(listOf("b"), clicks)
    }

    @Test
    fun `other events and unknown ids do nothing`() {
        val layout = DBusMenuLayout(listOf(item("a")))

        layout.dispatch(1, "hovered")
        layout.dispatch(99, "clicked")
        layout.dispatch(0, "clicked")

        assertEquals(emptyList(), clicks)
    }

    @Test
    fun `same labels keep the revision`() {
        val old = DBusMenuLayout(listOf(item("a"), Separator, item("b")), revision = 4)

        assertEquals(4, old.revisionFor(listOf(item("a"), Separator, item("b"))))
    }

    @Test
    fun `changed label or shape bumps the revision`() {
        val old = DBusMenuLayout(listOf(item("a"), item("b")), revision = 4)

        assertEquals(5, old.revisionFor(listOf(item("a"), item("c"))))
        assertNotEquals(4, old.revisionFor(listOf(item("a"))))
        assertNotEquals(4, old.revisionFor(listOf(item("a"), item("b", enabled = false))))
    }
}
