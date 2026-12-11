package app.pistelab.android.ui.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dehaze
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import app.pistelab.android.R
import app.pistelab.android.ui.i18n.UiText

@Immutable
data class WmoWeatherVisual(
    val icon: ImageVector,
    val label: UiText
)

/**
 * Maps standard Open-Meteo WMO weather interpretation codes (`0..99`) to localized labels and
 * high-contrast vector icons.
 */
object WmoWeatherMapper {

    fun map(weatherCode: Int?): WmoWeatherVisual {
        return when (weatherCode) {
            0 -> WmoWeatherVisual(
                icon = Icons.Outlined.WbSunny,
                label = UiText.StringResource(R.string.wmo_weather_clear)
            )
            1, 2 -> WmoWeatherVisual(
                icon = Icons.Outlined.WbCloudy,
                label = UiText.StringResource(R.string.wmo_weather_partly_cloudy)
            )
            3 -> WmoWeatherVisual(
                icon = Icons.Outlined.Cloud,
                label = UiText.StringResource(R.string.wmo_weather_overcast)
            )
            45, 48 -> WmoWeatherVisual(
                icon = Icons.Outlined.Dehaze,
                label = UiText.StringResource(R.string.wmo_weather_fog)
            )
            in 51..67, in 80..82 -> WmoWeatherVisual(
                icon = Icons.Outlined.WaterDrop,
                label = UiText.StringResource(R.string.wmo_weather_drizzle_rain)
            )
            71, 77 -> WmoWeatherVisual(
                icon = Icons.Outlined.AcUnit,
                label = UiText.StringResource(R.string.wmo_weather_snow_light)
            )
            73 -> WmoWeatherVisual(
                icon = Icons.Outlined.AcUnit,
                label = UiText.StringResource(R.string.wmo_weather_snow_moderate)
            )
            75 -> WmoWeatherVisual(
                icon = Icons.Outlined.AcUnit,
                label = UiText.StringResource(R.string.wmo_weather_snow_heavy)
            )
            85, 86 -> WmoWeatherVisual(
                icon = Icons.Outlined.AcUnit,
                label = UiText.StringResource(R.string.wmo_weather_snow_showers)
            )
            in 95..99 -> WmoWeatherVisual(
                icon = Icons.Outlined.Thunderstorm,
                label = UiText.StringResource(R.string.wmo_weather_thunderstorm)
            )
            else -> WmoWeatherVisual(
                icon = Icons.Outlined.Terrain,
                label = UiText.StringResource(R.string.wmo_weather_unknown)
            )
        }
    }
}
