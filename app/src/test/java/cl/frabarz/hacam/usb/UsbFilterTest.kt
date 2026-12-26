package cl.frabarz.hacam.usb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbFilterTest {
    @Test fun `matches only the CV60 vendor and product id`() {
        assertTrue(UsbFilter.isCamera(0x12D1, 0x109B))
        assertFalse(UsbFilter.isCamera(0x12D1, 0x107E))
        assertFalse(UsbFilter.isCamera(0x18D1, 0x4EE7))
    }
}
