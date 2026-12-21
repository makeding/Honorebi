package com.beeregg2001.komorebi.ui.home
import com.beeregg2001.komorebi.R

enum class UpgradeTourTargetId {
    NAV_RAIL,
    SYSTEM_STRIP,
    CONTENT_STAGE,
    DEEP_TV_SETTING,
    COMMENT_ENGINE_SETTING,
}

enum class UpgradeSpotlightShape {
    ROUNDED_RECT,
    CIRCLE,
}

enum class UpgradeCalloutPlacement {
    RIGHT_OF_TARGET,
    BELOW_RIGHT,
    BOTTOM_CENTER,
    BOTTOM_LEFT_BESIDE_RAIL,
    LEFT_SIDE_PANEL,
}

enum class UpgradeTourAction {
    OPEN_COMMENT_ENGINE_SETTINGS,
    OPEN_DEEP_TV_SETTINGS,
}

data class UpgradeTourStep(
    val targetId: UpgradeTourTargetId,
    val shape: UpgradeSpotlightShape,
    val badge: Int,
    val title: Int,
    val description: Int,
    val placement: UpgradeCalloutPlacement,
    val actionLabel: String? = null,
    val actionTarget: UpgradeTourAction? = null,
)

object UpgradeTourCatalog {
    const val VERSION_CODE_1_2_0 = 35
    const val VERSION_CODE_1_2_1 = 36
    const val VERSION_CODE_1_2_2 = 37

    fun tourIntroducedVersionFor(versionCode: Int): Int? =
        if (versionCode >= VERSION_CODE_1_2_0) VERSION_CODE_1_2_0 else null

    fun tourForVersion(versionCode: Int): List<UpgradeTourStep> {
        if (versionCode < VERSION_CODE_1_2_0) return emptyList()
        if (versionCode <= VERSION_CODE_1_2_2) {
            return listOf(
                UpgradeTourStep(
                    targetId = UpgradeTourTargetId.NAV_RAIL,
                    shape = UpgradeSpotlightShape.CIRCLE,
                    badge = R.string.home_tour_1,
                    title = R.string.home_tour_2,
                    description = R.string.home_tour_3,
                    placement = UpgradeCalloutPlacement.RIGHT_OF_TARGET,
                ),
                UpgradeTourStep(
                    targetId = UpgradeTourTargetId.CONTENT_STAGE,
                    shape = UpgradeSpotlightShape.ROUNDED_RECT,
                    badge = R.string.home_tour_4,
                    title = R.string.home_tour_5,
                    description = R.string.home_tour_6,
                    placement = UpgradeCalloutPlacement.BOTTOM_CENTER,
                ),
                UpgradeTourStep(
                    targetId = UpgradeTourTargetId.SYSTEM_STRIP,
                    shape = UpgradeSpotlightShape.ROUNDED_RECT,
                    badge = R.string.home_tour_7,
                    title = R.string.home_tour_8,
                    description = R.string.home_tour_9,
                    placement = UpgradeCalloutPlacement.BELOW_RIGHT,
                ),
                UpgradeTourStep(
                    targetId = UpgradeTourTargetId.DEEP_TV_SETTING,
                    shape = UpgradeSpotlightShape.ROUNDED_RECT,
                    badge = R.string.home_tour_10,
                    title = R.string.home_tour_11,
                    description = R.string.home_tour_12,
                    placement = UpgradeCalloutPlacement.LEFT_SIDE_PANEL,
                ),
                UpgradeTourStep(
                    targetId = UpgradeTourTargetId.COMMENT_ENGINE_SETTING,
                    shape = UpgradeSpotlightShape.ROUNDED_RECT,
                    badge = R.string.home_tour_13,
                    title = R.string.home_tour_14,
                    description = R.string.home_tour_15,
                    placement = UpgradeCalloutPlacement.BELOW_RIGHT,
                ),
            )
        }
        return listOf(
            UpgradeTourStep(
                targetId = UpgradeTourTargetId.NAV_RAIL,
                shape = UpgradeSpotlightShape.CIRCLE,
                badge = R.string.home_tour_16,
                title = R.string.home_tour_2,
                description = R.string.home_tour_3,
                placement = UpgradeCalloutPlacement.RIGHT_OF_TARGET,
            ),
            UpgradeTourStep(
                targetId = UpgradeTourTargetId.CONTENT_STAGE,
                shape = UpgradeSpotlightShape.ROUNDED_RECT,
                badge = R.string.home_tour_17,
                title = R.string.home_tour_18,
                description = R.string.home_tour_19,
                placement = UpgradeCalloutPlacement.BOTTOM_CENTER,
            ),
            UpgradeTourStep(
                targetId = UpgradeTourTargetId.SYSTEM_STRIP,
                shape = UpgradeSpotlightShape.ROUNDED_RECT,
                badge = R.string.home_tour_20,
                title = R.string.home_tour_8,
                description = R.string.home_tour_9,
                placement = UpgradeCalloutPlacement.BELOW_RIGHT,
            ),
            UpgradeTourStep(
                targetId = UpgradeTourTargetId.DEEP_TV_SETTING,
                shape = UpgradeSpotlightShape.ROUNDED_RECT,
                badge = R.string.home_tour_21,
                title = R.string.home_tour_22,
                description = R.string.home_tour_23,
                placement = UpgradeCalloutPlacement.LEFT_SIDE_PANEL,
            ),
            UpgradeTourStep(
                targetId = UpgradeTourTargetId.COMMENT_ENGINE_SETTING,
                shape = UpgradeSpotlightShape.ROUNDED_RECT,
                badge = R.string.home_tour_24,
                title = R.string.home_tour_25,
                description = R.string.home_tour_26,
                placement = UpgradeCalloutPlacement.BELOW_RIGHT,
            ),
        )
    }
}

fun shouldShowUpgradeLandingTour(
    lastSeenVersionCode: Int?,
    currentVersionCode: Int,
    isSettingsInitialized: Boolean,
    hasTourForCurrentVersion: Boolean,
    tourIntroducedVersionCode: Int = currentVersionCode,
): Boolean {
    if (!hasTourForCurrentVersion) return false
    if (lastSeenVersionCode == null) {
        return isSettingsInitialized
    }
    return lastSeenVersionCode < tourIntroducedVersionCode
}

fun shouldActivateUpgradeTourOverlay(
    hasTourSteps: Boolean,
    showMainContent: Boolean,
    isPlaybackActive: Boolean,
    isSettingsOpen: Boolean,
    isUpgradeTourControllingSettings: Boolean,
    hasBlockingOverlay: Boolean,
    isManualUpgradeTourOpen: Boolean,
    shouldAutoShowUpgradeTour: Boolean,
): Boolean = hasTourSteps &&
    showMainContent &&
    !isPlaybackActive &&
    (!isSettingsOpen || isUpgradeTourControllingSettings) &&
    !hasBlockingOverlay &&
    (isManualUpgradeTourOpen || shouldAutoShowUpgradeTour)
