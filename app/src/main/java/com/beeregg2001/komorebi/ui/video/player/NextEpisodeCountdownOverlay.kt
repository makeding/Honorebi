package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.RecordedProgram
import kotlinx.coroutines.delay

@Composable
internal fun NextEpisodeCountdownOverlay(
    program: RecordedProgram,
    progress: Float,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit
) {
    NextEpisodeCountdownOverlay(
        title = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
            program.title,
            enabled = LocalSpoilerBlurEnabled.current,
            isWatched = program.playbackPosition > 5.0,
        ),
        progress = progress,
        onPlayNow = onPlayNow,
        onCancel = onCancel,
    )
}

@Composable
internal fun NextEpisodeCountdownOverlay(
    title: String,
    progress: Float,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit
) {
    val playNowRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        // ここにフォーカスが載らないと、ルートのキーハンドラがカウントダウン中は
        // すべてのキーを素通しさせるため、リモコンが完全に無反応になる。リトライで確実に載せる。
        playNowRequester.safeRequestFocusWithRetry("RecordedPlayerCountdown")
    }

    Box(
        modifier = Modifier
            .padding(end = 48.dp, bottom = 64.dp)
            .width(420.dp)
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(8.dp))
            .border(
                1.dp,
                Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(8.dp)
            )
            .padding(18.dp)
            .onPreviewKeyEvent { event ->
                val isBack = event.key == Key.Back ||
                    event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                if (event.type == KeyEventType.KeyDown && isBack) {
                    onCancel()
                    true
                } else {
                    false
                }
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.video_ui_11fa3743d5d3),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.24f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlayNow,
                    modifier = Modifier.focusRequester(playNowRequester),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.video_text_2e66c3576bf9))
                }
                Button(
                    onClick = onCancel,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.video_text_bca84ea5c65f))
                }
            }
        }
    }
}
