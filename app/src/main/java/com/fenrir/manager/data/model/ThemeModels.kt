package com.fenrir.manager.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class NordicThemePreset(
    val displayName: String,
    val rune: String,
    val subtitle: String,
    val bgHex: Long,
    val surfaceHex: Long,
    val cardHex: Long,
    val borderHex: Long,
    val textPrimaryHex: Long,
    val textMutedHex: Long,
    val defaultAccentHex: Long
) {
    FENRIR_OBSIDIAN(
        displayName = "Fenrir Obsidian",
        rune = "ᚠ",
        subtitle = "Pitch black & burnished silver",
        bgHex = 0xFF080A0E,
        surfaceHex = 0xFF0F131A,
        cardHex = 0xFF151B24,
        borderHex = 0xFF252F3D,
        textPrimaryHex = 0xFFE3EAF2,
        textMutedHex = 0xFF8391A2,
        defaultAccentHex = 0xFFCBD5E1
    ),
    JORMUNGANDR_ABYSS(
        displayName = "Abyssal Steel",
        rune = "ᛉ",
        subtitle = "Deep sea-charcoal & cold teal",
        bgHex = 0xFF060C0F,
        surfaceHex = 0xFF0C161B,
        cardHex = 0xFF122027,
        borderHex = 0xFF203742,
        textPrimaryHex = 0xFFDCEBF0,
        textMutedHex = 0xFF7B9AA6,
        defaultAccentHex = 0xFF5FA8B8
    ),
    VALHALLA_ASH(
        displayName = "Valhalla Ash",
        rune = "ᚹ",
        subtitle = "Warm charcoal & ancient bronze",
        bgHex = 0xFF0D0B09,
        surfaceHex = 0xFF171310,
        cardHex = 0xFF201A16,
        borderHex = 0xFF382D24,
        textPrimaryHex = 0xFFEBE4DA,
        textMutedHex = 0xFF9E9080,
        defaultAccentHex = 0xFFCBA66E
    ),
    NIFLHEIM_FROST(
        displayName = "Niflheim Frost",
        rune = "ᚺ",
        subtitle = "Midnight slate & glacier ice",
        bgHex = 0xFF080D16,
        surfaceHex = 0xFF0F1826,
        cardHex = 0xFF162235,
        borderHex = 0xFF263854,
        textPrimaryHex = 0xFFE1ECFA,
        textMutedHex = 0xFF8096B5,
        defaultAccentHex = 0xFF7EB5E0
    ),
    ASGARD_ECLIPSE(
        displayName = "Asgard Eclipse",
        rune = "ᛟ",
        subtitle = "Matte onyx & muted rune gold",
        bgHex = 0xFF0C0A0F,
        surfaceHex = 0xFF15111B,
        cardHex = 0xFF1E1826,
        borderHex = 0xFF332940,
        textPrimaryHex = 0xFFEAE4F0,
        textMutedHex = 0xFF968AA3,
        defaultAccentHex = 0xFFD6B97A
    )
}

@Serializable
enum class NordicAccent(val displayName: String, val colorHex: Long) {
    FROST_SILVER("Frost Silver", 0xFFCBD5E1),
    GLACIER_ICE("Glacier Ice", 0xFF7EB5E0),
    RUNE_GOLD("Rune Gold", 0xFFD4AF6A),
    STEEL_TEAL("Steel Teal", 0xFF5FA8B8),
    EMBER_ASH("Blood Ember", 0xFFC46D6D),
    PINE_IRON("Nordic Pine", 0xFF6DA689),
    STORM_SLATE("Storm Violet", 0xFF9B8AC4)
}

@Serializable
enum class WallpaperStyle(val displayName: String, val subtitle: String) {
    PURE_DARK("Pure Obsidian", "Clean minimal dark surface"),
    RUNE_SCATTER("Elder Futhark", "Subtle etched ancient runes"),
    WOLF_CREST("Wolf Watermark", "Faint Fenrir emblem in center"),
    NORDIC_LATTICE("Nordic Lattice", "Fine diamond shield geometry"),
    AURORA_MIST("Polar Mist", "Soft low-contrast horizon glow"),
    CUSTOM_IMAGE("Custom Wallpaper", "Image chosen from your device")
}

@Serializable
enum class FontStyle(val displayName: String) {
    NORDIC_CLEAN("Nordic Sans"),
    CLASSIC_SERIF("Runic Serif"),
    MONO_FORGE("Forge Mono")
}

@Serializable
enum class TextScaleOption(val displayName: String, val multiplier: Float) {
    COMPACT("Compact", 0.92f),
    STANDARD("Standard", 1.0f),
    COMFORT("Comfort", 1.1f)
}

@Serializable
enum class CardDensity(val displayName: String) {
    STANDARD("Standard"),
    COMPACT("Compact")
}

@Serializable
enum class LauncherIconStyle(
    val displayName: String,
    val aliasClassName: String,
    val previewBgHex: Long,
    val previewFgHex: Long
) {
    OBSIDIAN("Fenrir Obsidian", "com.fenrir.manager.MainActivityObsidian", 0xFF0B0E14, 0xFFCFD8E3),
    FROST("Frost Silver", "com.fenrir.manager.MainActivityFrost", 0xFF08121E, 0xFF8ECAE6),
    GOLD("Rune Gold", "com.fenrir.manager.MainActivityGold", 0xFF110E0B, 0xFFD4AF6A),
    RUNE("Minimal Rune", "com.fenrir.manager.MainActivityRune", 0xFF0B0E14, 0xFFDCE4EE)
}

@Serializable
data class ThemeSettings(
    val preset: NordicThemePreset = NordicThemePreset.FENRIR_OBSIDIAN,
    val accent: NordicAccent = NordicAccent.FROST_SILVER,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.NORDIC_LATTICE,
    val customWallpaperPath: String = "",
    val wallpaperDimAlpha: Float = 0.72f,
    val fontStyle: FontStyle = FontStyle.NORDIC_CLEAN,
    val textScale: TextScaleOption = TextScaleOption.STANDARD,
    val cardDensity: CardDensity = CardDensity.STANDARD,
    val showRuneDecorations: Boolean = true,
    val launcherIcon: LauncherIconStyle = LauncherIconStyle.OBSIDIAN
)

@Serializable
data class NotificationSettings(
    val newAppAlerts: Boolean = true,
    val updateAlerts: Boolean = true,
    val releaseAnnouncements: Boolean = true,
    val downloadAlerts: Boolean = true,
    val backgroundCheckHours: Int = 12 // 0 = disabled, 6, 12, 24
)
