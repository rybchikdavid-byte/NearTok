package com.neartok.app.presentation.customization

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.neartok.app.core.model.FeedFilter
import com.neartok.app.core.model.RegionConfig
import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class DoubleTapAction { LIKE, PLAY_PAUSE, NONE }

enum class LongPressAction { SPEED_2X, PAUSE, NONE }

enum class SwipeGestureMode { SEEK, BRIGHTNESS_VOLUME, NONE }

@Immutable
@Serializable
data class CustomizationConfig(
    // --- Оформление ---
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    /** ARGB; null = системный акцент. */
    val accentColor: Long? = null,
    /** id .bip-плагина, чья палитра применяется поверх темы. */
    val pluginThemeId: String? = null,
    val cornerRadiusDp: Float = 26f,
    val blurEnabled: Boolean = true,
    val blurRadiusDp: Float = 20f,
    val glassAlpha: Float = 0.58f,

    // --- Оверлей видео ---
    val overlayAlpha: Float = 1f,
    val actionButtonSizeDp: Float = 46f,
    val actionButtonSpacingDp: Float = 12f,
    val actionIconSizeDp: Float = 24f,
    val actionRailPaddingDp: Float = 12f,
    val showLike: Boolean = true,
    val showComments: Boolean = true,
    val showShare: Boolean = true,
    val showDownload: Boolean = true,
    val showAiFigure: Boolean = true,
    val showFollow: Boolean = true,
    val showMusic: Boolean = true,
    val cleanMode: Boolean = false,
    val showStats: Boolean = true,

    // --- Типографика ---
    val descriptionFontScale: Float = 1f,
    val commentFontScale: Float = 1f,

    // --- Жесты ---
    val doubleTapAction: DoubleTapAction = DoubleTapAction.LIKE,
    val longPressAction: LongPressAction = LongPressAction.SPEED_2X,
    val swipeMode: SwipeGestureMode = SwipeGestureMode.SEEK,
    val haptics: Boolean = true,

    // --- Лента / призрак ---
    val ghostMode: Boolean = false,
    val hideLive: Boolean = true,
    val hideAds: Boolean = true,
    val hideSlideshows: Boolean = false,
    val minLikes: Long = 0L,
    val blockedKeywords: List<String> = emptyList(),

    // --- Регион ---
    val regionSpoofEnabled: Boolean = false,
    val region: String = "US",
    val mcc: String = "310",
    val mnc: String = "260",
    val carrierRegion: String = "US",
    val sysRegion: String = "US",

    // --- Плеер / сеть / ИИ ---
    val playbackSpeed: Float = 1f,
    val preloadCount: Int = 2,
    val cacheSizeMb: Int = 512,
    val aiEndpoint: String = "",
    val aiApiKey: String = "",
    val saveDeletedMessages: Boolean = true,
) {
    val accent: Color?
        get() = accentColor?.let { Color(it.toInt()) }

    fun toFeedFilter(): FeedFilter = FeedFilter(
        blockedKeywords = blockedKeywords,
        minLikes = minLikes,
        hideLive = hideLive,
        hideAds = hideAds,
        hideSlideshows = hideSlideshows,
    )

    fun toRegionConfig(): RegionConfig = RegionConfig(
        enabled = regionSpoofEnabled,
        region = region,
        mcc = mcc,
        mnc = mnc,
        carrierRegion = carrierRegion,
        sysRegion = sysRegion,
    )
}
