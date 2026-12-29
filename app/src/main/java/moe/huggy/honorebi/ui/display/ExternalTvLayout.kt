package moe.huggy.honorebi.ui.display

import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlin.math.roundToInt

/** Keep the TV canvas in dp. PlayerSurface still measures in the original window pixels. */
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun ExternalTvLayout(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), propagateMinConstraints = true) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val system = LocalConfiguration.current
        val fontScale = LocalDensity.current.fontScale
        val scale = minOf(width / 960f, height / 540f).coerceAtLeast(1f)
        val density = remember(scale, fontScale) { Density(scale, fontScale) }
        val configuration = remember(system, width, height) {
            Configuration(system).apply {
                densityDpi = (scale * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
                screenWidthDp = (width / scale).roundToInt()
                screenHeightDp = (height / scale).roundToInt()
                smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
            }
        }
        CompositionLocalProvider(LocalDensity provides density, LocalConfiguration provides configuration) {
            KomorebiTheme(content = content)
        }
    }
}
