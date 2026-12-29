package moe.huggy.honorebi.ui.mobile

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.ProvideKomorebiPalette

@Composable
internal fun MobileTheme(theme: AppTheme, content: @Composable () -> Unit) {
    ProvideKomorebiPalette(theme) {
        val colors = KomorebiTheme.colors
        val scheme = remember(colors) {
            val base = if (colors.isDark) darkColorScheme() else lightColorScheme()
            base.copy(
                primary = colors.accent, onPrimary = colors.onAccent,
                secondary = colors.accent, onSecondary = colors.onAccent,
                secondaryContainer = colors.accentSoft, onSecondaryContainer = colors.accent,
                surface = colors.surface, onSurface = colors.textPrimary,
                surfaceContainer = colors.surface, surfaceContainerHigh = colors.surface2,
                surfaceVariant = colors.surface2, onSurfaceVariant = colors.textSecondary,
                background = colors.background, onBackground = colors.textPrimary,
                outline = colors.textMuted, outlineVariant = colors.borderSubtle,
                error = colors.danger,
            )
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
