package cl.frabarz.hacam.camera

data class SettingOption(val value: Int, val label: String)

object SettingsOptions {
    private val photo = listOf(SettingOption(3, "5376x2688"), SettingOption(4, "3840x1920"))
    private val video = listOf(SettingOption(9, "1920x960"), SettingOption(10, "1280x640"))
    private val ev = listOf(
        "-2.0", "-1.67", "-1.33", "-1.0", "-0.67", "-0.33", "0.0",
        "+0.33", "+0.67", "+1.0", "+1.33", "+1.67", "+2.0",
    ).mapIndexed { index, label -> SettingOption(index, label) }
    private val whiteBalance = listOf("Auto", "Sunny", "Cloudy", "Tungsten", "Fluorescent")
        .mapIndexed { index, label -> SettingOption(index, label) }
    private val filters = listOf(
        "None", "Faded", "Nimbus", "Tea", "Twilight", "Sapphire", "Vintage", "Greyscale", "Newspaper",
    ).mapIndexed { index, label -> SettingOption(index, label) }
    private val bitrate = listOf(0 to "Unset", 4 to "Low", 8 to "Medium", 16 to "High")
        .map { (value, label) -> SettingOption(value, label) }
    private val logo = listOf(0 to "None", 1 to "Huawei logo").map { (value, label) -> SettingOption(value, label) }

    fun forSetting(setting: CameraSetting): List<SettingOption> = when (setting) {
        CameraSetting.PHOTO_RESOLUTION -> photo
        CameraSetting.VIDEO_RESOLUTION -> video
        CameraSetting.EV -> ev
        CameraSetting.WHITE_BALANCE -> whiteBalance
        CameraSetting.FILTER -> filters
        CameraSetting.BITRATE -> bitrate
        CameraSetting.LOGO -> logo
    }
}

data class CameraSettings(
    val photoResolution: Int = 4,
    val videoResolution: Int = 10,
    val ev: Int = 0,
    val whiteBalance: Int = 0,
    val filter: Int = 0,
    val bitrate: Int = 0,
    val logo: Int = 0,
)

fun CameraSettings.value(setting: CameraSetting): Int = when (setting) {
    CameraSetting.PHOTO_RESOLUTION -> photoResolution
    CameraSetting.VIDEO_RESOLUTION -> videoResolution
    CameraSetting.EV -> ev
    CameraSetting.WHITE_BALANCE -> whiteBalance
    CameraSetting.FILTER -> filter
    CameraSetting.BITRATE -> bitrate
    CameraSetting.LOGO -> logo
}

fun CameraSettings.with(setting: CameraSetting, value: Int): CameraSettings = when (setting) {
    CameraSetting.PHOTO_RESOLUTION -> copy(photoResolution = value)
    CameraSetting.VIDEO_RESOLUTION -> copy(videoResolution = value)
    CameraSetting.EV -> copy(ev = value)
    CameraSetting.WHITE_BALANCE -> copy(whiteBalance = value)
    CameraSetting.FILTER -> copy(filter = value)
    CameraSetting.BITRATE -> copy(bitrate = value)
    CameraSetting.LOGO -> copy(logo = value)
}
