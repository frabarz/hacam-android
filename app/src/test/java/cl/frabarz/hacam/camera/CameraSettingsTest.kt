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
        assertEquals((0..12).toList(), SettingsOptions.forSetting(CameraSetting.EV).map { it.value })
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
}
