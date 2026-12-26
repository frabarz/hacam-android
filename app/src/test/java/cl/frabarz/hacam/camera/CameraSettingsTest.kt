package cl.frabarz.hacam.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSettingsTest {
    @Test fun `setting codes match Rust SettingType`() {
        assertEquals(3, CameraSetting.PHOTO_RESOLUTION.code)
        assertEquals(4, CameraSetting.VIDEO_RESOLUTION.code)
        assertEquals(7, CameraSetting.EV.code)
        assertEquals(8, CameraSetting.WHITE_BALANCE.code)
        assertEquals(9, CameraSetting.FILTER.code)
        assertEquals(12, CameraSetting.BITRATE.code)
        assertEquals(17, CameraSetting.LOGO.code)
    }

    @Test fun `option lists include exact protocol values`() {
        assertEquals(listOf(3, 4), SettingsOptions.forSetting(CameraSetting.PHOTO_RESOLUTION).map { it.value })
        assertEquals(listOf(9, 10), SettingsOptions.forSetting(CameraSetting.VIDEO_RESOLUTION).map { it.value })
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 0, 7, 8, 9, 10, 11, 12), SettingsOptions.forSetting(CameraSetting.EV).map { it.value })
        assertEquals(
            listOf("-2.0", "-1.67", "-1.33", "-1.0", "-0.67", "-0.33", "0.0", "+0.33", "+0.67", "+1.0", "+1.33", "+1.67", "+2.0"),
            SettingsOptions.forSetting(CameraSetting.EV).map { it.label },
        )
        assertEquals((0..4).toList(), SettingsOptions.forSetting(CameraSetting.WHITE_BALANCE).map { it.value })
        assertEquals((0..8).toList(), SettingsOptions.forSetting(CameraSetting.FILTER).map { it.value })
        assertEquals(listOf(0, 4, 8, 16), SettingsOptions.forSetting(CameraSetting.BITRATE).map { it.value })
        assertEquals(listOf(0, 1), SettingsOptions.forSetting(CameraSetting.LOGO).map { it.value })
    }

    @Test fun `default settings use low photo and low video codes`() {
        val defaults = CameraSettings()
        assertEquals(4, defaults.photoResolution)
        assertEquals(10, defaults.videoResolution)
        assertEquals(0, defaults.ev)
    }

    @Test fun `with updates one setting and preserves the rest`() {
        val updated = CameraSettings().with(CameraSetting.FILTER, 5)
        assertEquals(5, updated.filter)
        assertEquals(4, updated.photoResolution)
        assertTrue(updated.value(CameraSetting.FILTER) == 5)
    }

    @Test fun `EV slider positions map to protocol codes from minus two to plus two`() {
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 0, 7, 8, 9, 10, 11, 12),
            (0..12).map { EvScale.valueAt(it) },
        )
        assertEquals("0.0", EvScale.labelAt(6))
        assertEquals("+2.0", EvScale.labelAt(12))
        assertEquals(6, EvScale.positionOf(0))
        for (code in 0..12) assertEquals(code, EvScale.valueAt(EvScale.positionOf(code)))
    }
}
