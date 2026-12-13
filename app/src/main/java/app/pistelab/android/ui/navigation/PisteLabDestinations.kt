package app.pistelab.android.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import app.pistelab.android.R
import kotlinx.serialization.Serializable

@Serializable
data object LiveTrackingRoute

@Serializable
data object HistoryRoute

@Serializable
data object SettingsRoute

@Serializable
data object SosRoute {
    const val DEEP_LINK_URI = "pistelab://sos"
}

@Serializable
data class SessionDetailRoute(
    val sessionId: String,
    val openSkiCard: Boolean = false
)

@Serializable
data class TrimSessionRoute(val sessionId: String)

@Serializable
data class RunCompareRoute(
    val sessionId: String,
    val initialSegmentId: String,
    val targetSegmentBId: String = ""
)

@Serializable
data class RunReplayRoute(
    val sessionId: String,
    val segmentId: String = "",
    val segmentIdsCsv: String = ""
)

@Serializable
data class GroupRoute(
    val initialRoomCode: String = ""
) {
    companion object {
        const val DEEP_LINK_PREFIX = "pistelab://group"
    }
}

@Serializable
data object SeasonPassportRoute

@Serializable
data class OnboardingRoute(
    val initialStep: Int = 0,
    val isRevisit: Boolean = false
)

enum class TopLevelDestination(
    val route: Any,
    @param:StringRes val labelResId: Int,
    val icon: ImageVector,
    val deepLinkUriPattern: String
) {
    LIVE_TRACKING(
        route = LiveTrackingRoute,
        labelResId = R.string.nav_live_tracking,
        icon = Icons.Outlined.DownhillSkiing,
        deepLinkUriPattern = "pistelab://tracking"
    ),
    GROUP(
        route = GroupRoute(),
        labelResId = R.string.nav_group,
        icon = Icons.Outlined.Groups,
        deepLinkUriPattern = GroupRoute.DEEP_LINK_PREFIX
    ),
    HISTORY(
        route = HistoryRoute,
        labelResId = R.string.nav_history,
        icon = Icons.Outlined.History,
        deepLinkUriPattern = "pistelab://history"
    ),
    SETTINGS(
        route = SettingsRoute,
        labelResId = R.string.nav_settings,
        icon = Icons.Outlined.Settings,
        deepLinkUriPattern = "pistelab://settings"
    )
}
