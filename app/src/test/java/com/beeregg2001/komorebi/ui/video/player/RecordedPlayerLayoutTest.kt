package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ChapterInfo
import com.beeregg2001.komorebi.viewmodel.ProgramDetailRequest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackUiCapabilities
import com.beeregg2001.komorebi.ui.player.formatPlayerWallClock
import com.beeregg2001.komorebi.ui.player.PlayerProgramPanel
import com.beeregg2001.komorebi.ui.player.PlayerTimelineRow
import com.beeregg2001.komorebi.ui.player.PlayerTimelineTrack
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = android.app.Application::class,
    // Match the other Robolectric suites; mixed native runtimes collide on the font ZIP filesystem.
    sdk = [28],
    qualifiers = "ja-rJP-w960dp-h540dp-land-mdpi"
)
class RecordedPlayerLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun smbClockPreservesEtaAndFollowsModesPanelsAndVisibleLifecycle() {
        val mode = mutableStateOf(com.beeregg2001.komorebi.data.PlayerClockMode.ALWAYS_ON)
        val surface = mutableStateOf("controls")
        val format = mutableStateOf("24H")
        var time = java.time.ZonedDateTime.parse("2026-10-21T19:00:00+09:00[Asia/Tokyo]")
        var reads = 0
        composeRule.setContent {
            KomorebiTheme {
                Box(Modifier.size(960.dp, 540.dp)) {
                    SmbWallClock(format.value, mode.value,
                        showControls = surface.value != "hidden",
                        isSubMenuOpen = surface.value == "menu",
                        isProgramInfoOpen = surface.value == "info",
                        cropMode = if (surface.value == "crop") com.beeregg2001.komorebi.ui.player.PlayerCropMode.MENU
                            else com.beeregg2001.komorebi.ui.player.PlayerCropMode.HIDDEN,
                        isPiPMode = surface.value == "pip", now = { reads++; time })
                }
            }
        }
        composeRule.onNodeWithText("19:00").assertIsDisplayed()
        composeRule.onNodeWithText("終了時刻未定").assertIsDisplayed()
        composeRule.onNodeWithText("終了予定", substring = true).assertDoesNotExist()
        val bounds = composeRule.onNodeWithTag("smb-wall-clock").getUnclippedBoundsInRoot()
        assertEquals(24.dp, bounds.left)
        assertEquals(24.dp, bounds.top)
        for (hidden in listOf("hidden", "menu", "info", "crop", "pip")) {
            composeRule.runOnIdle { surface.value = hidden }
            composeRule.onNodeWithTag("smb-wall-clock").assertDoesNotExist()
            val hiddenReads = reads
            composeRule.mainClock.advanceTimeBy(2_000)
            assertEquals(hiddenReads, reads)
            composeRule.runOnIdle { time = time.plusMinutes(1); surface.value = "controls" }
            composeRule.onNodeWithText(formatPlayerWallClock(time, "24H")).assertIsDisplayed()
            assertEquals(bounds, composeRule.onNodeWithTag("smb-wall-clock").getUnclippedBoundsInRoot())
        }
        for (selected in com.beeregg2001.komorebi.data.PlayerClockMode.entries) {
            composeRule.runOnIdle { mode.value = selected }
            composeRule.onNodeWithTag("smb-wall-clock").assertIsDisplayed()
            composeRule.onNodeWithText("終了時刻未定").assertIsDisplayed()
            if (selected == com.beeregg2001.komorebi.data.PlayerClockMode.ALWAYS_OFF)
                composeRule.onNodeWithText(formatPlayerWallClock(time, "24H")).assertDoesNotExist()
            else composeRule.onNodeWithText(formatPlayerWallClock(time, "24H")).assertIsDisplayed()
        }
        composeRule.runOnIdle { mode.value = com.beeregg2001.komorebi.data.PlayerClockMode.ALWAYS_ON; format.value = "12H" }
        composeRule.onNodeWithText(formatPlayerWallClock(time, "12H")).assertIsDisplayed()
        assertEquals(bounds, composeRule.onNodeWithTag("smb-wall-clock").getUnclippedBoundsInRoot())
    }

    @Test
    fun hidingCurrentTimePreservesRecordedEndTimeAndClockBounds() {
        val show = mutableStateOf(true)
        composeRule.setContent {
            KomorebiTheme {
                RecordedWallClock("24H", now = { java.time.ZonedDateTime.parse("2026-10-21T19:00:00+09:00[Asia/Tokyo]") },
                    durationMs = 3_600_000, showCurrentTime = show.value)
            }
        }
        val bounds = composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("19:00").assertIsDisplayed()
        composeRule.runOnIdle { show.value = false }
        composeRule.onNodeWithText("19:00").assertDoesNotExist()
        composeRule.onNodeWithText("20:00 終了予定").assertIsDisplayed()
        assertEquals(bounds, composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot())
    }

    @Test
    fun recordedWallClockUpdatesEndTimeWhenCmSkipModeChanges() {
        val mode = mutableStateOf(com.beeregg2001.komorebi.data.model.CmSkipMode.OFF)
        val chapters = listOf(
            ChapterInfo(startTimeMs = 600_000L, endTimeMs = 1_200_000L, isCm = true),
        )
        composeRule.setContent {
            KomorebiTheme {
                RecordedWallClock(
                    "24H",
                    now = { java.time.ZonedDateTime.parse("2026-10-21T19:00:00+09:00[Asia/Tokyo]") },
                    durationMs = 3_600_000,
                    cmSkipMode = mode.value,
                    chapters = chapters,
                )
            }
        }
        composeRule.onNodeWithText("20:00 終了予定").assertIsDisplayed()
        composeRule.runOnIdle { mode.value = com.beeregg2001.komorebi.data.model.CmSkipMode.MANUAL }
        composeRule.onNodeWithText("20:00 終了予定").assertIsDisplayed()
        composeRule.runOnIdle { mode.value = com.beeregg2001.komorebi.data.model.CmSkipMode.AUTO }
        composeRule.onNodeWithText("19:50 終了予定").assertIsDisplayed()
    }

    @Test
    fun liveStatus_matchesRecordedCornerGeometryAndStopsClockWhenHidden() {
        val visible = mutableStateOf(true)
        val live = mutableStateOf(true)
        val format = mutableStateOf("24H")
        val name = mutableStateOf("NHK総合")
        val logo = mutableStateOf("")
        var time = java.time.ZonedDateTime.parse("2026-10-11T23:59:59+09:00[Asia/Tokyo]")
        var reads = 0
        val now = { reads++; time }
        composeRule.setContent {
            KomorebiTheme {
                Box(Modifier.size(960.dp, 540.dp)) {
                    if (visible.value) {
                        if (live.value) {
                            com.beeregg2001.komorebi.ui.live.StatusOverlay(
                                channel = com.beeregg2001.komorebi.data.model.Channel(
                                    id = "1", displayChannelId = "GR011", name = name.value,
                                    channelNumber = "011", type = "GR", isWatchable = true,
                                    isDisplay = true, programPresent = null, programFollowing = null,
                                ),
                                logoUrl = logo.value, shouldCropLogo = false,
                                timeFormatSetting = format.value, now = now,
                            )
                        } else {
                            RecordedWallClock(format.value, Modifier.offset(24.dp, 24.dp), now)
                            RecordedProgramStatus(testProgram(), format.value, RecordedProgramPresentation())
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithText("23:59").assertIsDisplayed()
        composeRule.onNodeWithTag("live-channel-name").assertTextEquals("NHK総合")
        composeRule.onNodeWithText("地デジ011").assertDoesNotExist()
        val clock = composeRule.onNodeWithTag("live-wall-clock").getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithTag("live-channel-status").getUnclippedBoundsInRoot()
        assertEquals(24.dp, clock.left)
        assertEquals(24.dp, clock.top)
        assertEquals(256.dp, clock.width)
        assertEquals(56.dp, clock.height)
        assertEquals(24.dp, card.top)
        assertEquals(936.dp, card.right)
        assertEquals(48.dp, card.height)
        composeRule.runOnIdle { live.value = false }
        assertEquals(clock, composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot())
        assertEquals(card, composeRule.onNodeWithTag("recorded-channel-status").getUnclippedBoundsInRoot())
        composeRule.runOnIdle { live.value = true; time = time.plusMinutes(1) }
        composeRule.onNodeWithText("00:00").assertIsDisplayed()
        composeRule.runOnIdle { format.value = "12H" }
        composeRule.onNodeWithText("午前 12:00").assertIsDisplayed()
        composeRule.runOnIdle { time = time.withZoneSameInstant(java.time.ZoneId.of("UTC")) }
        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.onNodeWithText("午後 3:00").assertIsDisplayed()
        assertEquals(clock, composeRule.onNodeWithTag("live-wall-clock").getUnclippedBoundsInRoot())
        assertEquals(card, composeRule.onNodeWithTag("live-channel-status").getUnclippedBoundsInRoot())
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        val hiddenReads = reads
        composeRule.mainClock.advanceTimeBy(3_000)
        assertEquals(hiddenReads, reads)
        composeRule.runOnIdle { time = time.plusHours(1); format.value = "28H"; visible.value = true }
        composeRule.onNodeWithText("16:00").assertIsDisplayed()
        for (nextName in listOf("", "長いチャンネル名称".repeat(30), "NHK総合")) {
            composeRule.runOnIdle { name.value = nextName; logo.value = "unsupported-logo-model" }
            val nextCard = composeRule.onNodeWithTag("live-channel-status").getUnclippedBoundsInRoot()
            assertEquals(card.top, nextCard.top)
            assertEquals(card.right, nextCard.right)
            assertEquals(card.height, nextCard.height)
            assertTrue(nextCard.left > clock.right)
            composeRule.onNodeWithTag("live-channel-name")
                .assertTextEquals(nextName.ifBlank { "チャンネル情報なし" }).assertIsDisplayed()
            composeRule.onNodeWithTag("channel-logo-fallback").assertIsDisplayed()
        }
    }

    @Test
    fun wallClockTracksSystemTimeAndZoneAndStopsWhenHiddenWithoutMovingControls() {
        val visible = mutableStateOf(true)
        val format = mutableStateOf("24H")
        val modern = mutableStateOf(false)
        val playing = mutableStateOf(true)
        val seeking = mutableStateOf(false)
        var time = java.time.ZonedDateTime.parse("2026-09-13T23:59:59+09:00[Asia/Tokyo]")
        var reads = 0
        val now = { reads++; time }
        composeRule.setContent {
            KomorebiTheme {
                Box(Modifier.size(960.dp, 540.dp)) {
                    if (visible.value) {
                        RecordedWallClock(format.value, Modifier.offset(24.dp, 24.dp), now, durationMs = 3_600_000)
                        RecordedProgramStatus(testProgram(), format.value, RecordedProgramPresentation())
                    }
                    controls(modern.value, playing.value, seeking.value)
                }
            }
        }
        composeRule.onNodeWithText("23:59").assertIsDisplayed()
        composeRule.onNodeWithText("翌日 00:59 終了予定").assertIsDisplayed()
        val clockBounds = composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot()
        assertEquals(24.dp, clockBounds.left)
        assertEquals(24.dp, clockBounds.top)
        assertEquals(256.dp, clockBounds.width)
        assertEquals(56.dp, clockBounds.bottom - clockBounds.top)
        val statusBounds = composeRule.onNodeWithTag("recorded-status-time").getUnclippedBoundsInRoot()
        for (style in listOf(false, true)) {
            composeRule.runOnIdle { modern.value = style; playing.value = true; seeking.value = false }
            composeRule.mainClock.advanceTimeBy(500)
            if (style) composeRule.onNodeWithTag("playback-track").requestFocus()
            val bounds = controlBounds()
            composeRule.runOnIdle { time = time.plusMinutes(1); playing.value = false; seeking.value = true }
            composeRule.mainClock.advanceTimeBy(1_100)
            composeRule.onNodeWithText(formatPlayerWallClock(time, "24H")).assertIsDisplayed()
            assertEquals(bounds, controlBounds())
            assertEquals(clockBounds, composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot())
            if (style) composeRule.onNodeWithTag("playback-track").assertIsFocused()
        }
        composeRule.runOnIdle { format.value = "12H" }
        composeRule.onNodeWithText("午前 12:01").assertIsDisplayed()
        composeRule.runOnIdle { time = time.withZoneSameInstant(java.time.ZoneId.of("UTC")) }
        composeRule.mainClock.advanceTimeBy(1_100)
        composeRule.onNodeWithText("午後 3:01").assertIsDisplayed()
        assertEquals(statusBounds, composeRule.onNodeWithTag("recorded-status-time").getUnclippedBoundsInRoot())
        assertEquals(clockBounds, composeRule.onNodeWithTag("recorded-wall-clock").getUnclippedBoundsInRoot())
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        val hiddenReads = reads
        composeRule.mainClock.advanceTimeBy(3_000)
        assertEquals(hiddenReads, reads)
        composeRule.onNodeWithTag("recorded-wall-clock").assertDoesNotExist()
        composeRule.runOnIdle { time = time.plusHours(2); visible.value = true }
        composeRule.onNodeWithText("午後 5:01").assertIsDisplayed()
        composeRule.onNodeWithText("午後 6:01 終了予定").assertIsDisplayed()
    }

    @Test
    fun hdrTileIsAbsentForIneligibleContent() {
        val eligible = mutableStateOf(false)
        composeRule.setContent { KomorebiTheme { menu(hdrSupported = eligible.value) } }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText("HDR 表示").assertDoesNotExist()
        composeRule.onNodeWithText("番組情報").assertIsFocused()
        val bounds = composeRule.onNodeWithText("番組情報").getUnclippedBoundsInRoot()
        composeRule.runOnIdle { eligible.value = true }
        composeRule.onNodeWithText("HDR 表示").assertExists()
        composeRule.onNodeWithText("番組情報").assertIsFocused()
        assertEquals(bounds, composeRule.onNodeWithText("番組情報").getUnclippedBoundsInRoot())
        composeRule.onNodeWithText("HDR 表示").requestFocus()
        composeRule.onNodeWithText("HDR 表示").assertIsFocused()
        composeRule.runOnIdle { eligible.value = false }
        composeRule.onNodeWithText("HDR 表示").assertDoesNotExist()
        composeRule.onNodeWithText("番組情報").assertIsFocused()
    }

    @Test
    fun recordedChannelCard_keepsTimeBelowLiveStyleChannel_whenChannelIsMissing() {
        val program = mutableStateOf(testProgram())
        composeRule.setContent {
            KomorebiTheme {
                RecordedProgramStatus(program.value, "24H", RecordedProgramPresentation())
            }
        }
        composeRule.onNodeWithTag("recorded-channel-name").assertTextEquals("NHK総合").assertIsDisplayed()
        composeRule.onNodeWithText("地デジ011").assertDoesNotExist()
        val card = composeRule.onNodeWithTag("recorded-channel-status").getUnclippedBoundsInRoot()
        val time = composeRule.onNodeWithTag("recorded-status-time").getUnclippedBoundsInRoot()
        assertEquals(androidx.compose.ui.unit.Dp(48f), (card.bottom - card.top))
        assertEquals(card.bottom, time.top)
        composeRule.onNodeWithText(formatBroadcastTime(program.value.startTime, program.value.endTime, "24H")!!)
            .assertIsDisplayed()
        composeRule.runOnIdle { program.value = program.value.copy(channel = null) }
        assertEquals(time, composeRule.onNodeWithTag("recorded-status-time").getUnclippedBoundsInRoot())
        val missingCard = composeRule.onNodeWithTag("recorded-channel-status").getUnclippedBoundsInRoot()
        assertEquals(card.bottom - card.top, missingCard.bottom - missingCard.top)
    }

    @Test
    fun quickMenu_defaultsAndReturnsToProgramInfo_andOpensItFromTheTile() {
        val visible = mutableStateOf(true)
        var opened = 0
        composeRule.setContent {
            KomorebiTheme {
                menu(
                    isVisible = visible.value,
                    onProgramInfo = { opened += 1 },
                    onCloseMenu = {}
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText("番組情報").assertIsFocused().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.runOnIdle { assertEquals(1, opened) }

        composeRule.runOnIdle { visible.value = false }
        composeRule.runOnIdle { visible.value = true }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText("番組情報").assertIsFocused()
    }

    @Test
    fun smbMenu_keepsCommonTilesInTheRecordedGeometry_andDisablesProviderOnlyActions() {
        composeRule.setContent {
            KomorebiTheme {
                menu(
                    mediaInfo = PlaybackMediaInfo(
                        stableId = "smb:/media/test.ts",
                        title = "local.ts",
                    ),
                    currentProgram = null,
                    capabilities = PlaybackUiCapabilities.Smb,
                )
            }
        }

        val titles = listOf("クイック選局", "サムネイル", "音声切替", "番組情報", "画質", "再生速度", "字幕", "L字クロップ", "CMスキップ", "実況コメント", "データ放送")
        // The row remains scrollable at TV widths: composition and enabled state must be
        // stable even for tiles initially outside the viewport.
        titles.forEach { title -> composeRule.onNodeWithText(title).assertExists() }
        composeRule.onNodeWithText("HDR 表示").assertDoesNotExist()
        val bounds = listOf("クイック選局", "サムネイル", "音声切替", "番組情報", "画質")
            .map { title -> composeRule.onNodeWithText(title).assertIsDisplayed().getUnclippedBoundsInRoot() }
        assertEquals(bounds.first().bottom - bounds.first().top, bounds[3].bottom - bounds[3].top)
        assertEquals(bounds.first().bottom - bounds.first().top, bounds.last().bottom - bounds.last().top)
        composeRule.onNodeWithText("クイック選局").assertIsNotEnabled()
        composeRule.onNodeWithText("サムネイル").assertIsNotEnabled()
        composeRule.onNodeWithText("画質").assertIsNotEnabled()
        composeRule.onNodeWithText("CMスキップ").assertIsNotEnabled()
        composeRule.onNodeWithText("実況コメント").assertIsNotEnabled()
    }

    @Test
    fun quickMenu_keepsTheRequiredTileOrder_forHorizontalRemoteNavigation() {
        composeRule.setContent {
            KomorebiTheme { menu() }
        }

        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText("番組情報").assertIsFocused()
        composeRule.onNodeWithText("番組情報").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("画質").assertIsFocused().performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("再生速度").assertIsFocused()
        composeRule.onNodeWithText("再生速度").performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.onNodeWithText("画質").assertIsFocused().performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.onNodeWithText("番組情報").assertIsFocused()
        composeRule.onNodeWithText("番組情報").performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.onNodeWithText("音声切替").assertIsFocused()
        composeRule.onNodeWithText("音声切替").performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.onNodeWithText("サムネイル").assertIsFocused()
        composeRule.onNodeWithText("サムネイル").performKeyInput {
            keyDown(Key.DirectionLeft)
            keyUp(Key.DirectionLeft)
        }
        composeRule.onNodeWithText("クイック選局").assertIsFocused()

        composeRule.onNodeWithText("クイック選局").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("サムネイル").assertIsFocused()
        composeRule.onNodeWithText("サムネイル").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("音声切替").assertIsFocused()
        composeRule.onNodeWithText("音声切替").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.onNodeWithText("番組情報").assertIsFocused()
    }

    @Test
    fun dedicatedQuickEntry_focusesAQuickRecordingAndSelectsItWithConfirm() {
        val selected = mutableStateOf<RecordedProgram?>(null)
        val quickRecording = testProgram(title = "専用入口番組")
        composeRule.setContent {
            KomorebiTheme {
                menu(
                    quickPrograms = listOf(quickRecording),
                    openQuickVideosInitially = true,
                    onVideoSelect = { selected.value = it }
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText("専用入口番組").assertIsFocused().performKeyInput {
            keyDown(Key.Enter)
            keyUp(Key.Enter)
        }
        composeRule.runOnIdle { assertEquals(quickRecording.id, selected.value?.id) }
    }

    @Test
    fun programPanel_keepsItsPanelAndFeedbackBoundsForMissingAndLongContent() {
        val missing = mutableStateOf(false)
        composeRule.setContent {
            KomorebiTheme {
                PlayerProgramPanel(
                    channelName = "NHK総合",
                    logoUrl = "",
                    shouldCropLogo = false,
                    title = if (missing.value) "番組情報なし" else "長い番組タイトル".repeat(16),
                    description = if (missing.value) null else "本文".repeat(600),
                    detail = if (missing.value) null else mapOf("出演者" to "出演者情報".repeat(200)),
                    metadata = listOf("放送日時" to "2026/08/10(月) 23:55 - 2026/08/11(火) 00:25"),
                    scrollState = rememberScrollState(),
                    feedbackHeight = 88.dp,
                    feedback = {
                        Column(Modifier.fillMaxWidth()) {
                            PlayerTimelineRow(1_000L, 10_000L) {
                                PlayerTimelineTrack(1_000L, 10_000L)
                            }
                            Text("下キーでスクロール", modifier = Modifier.testTag("program-feedback-hint"))
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithTag("program-panel").assertIsDisplayed()
        val readyPanelBounds = composeRule.onNodeWithTag("program-panel").getUnclippedBoundsInRoot()
        val readyFeedbackBounds = composeRule.onNodeWithTag("program-feedback").getUnclippedBoundsInRoot()
        val trackBounds = composeRule.onNodeWithTag("playback-track").getUnclippedBoundsInRoot()
        assertTrue(trackBounds.top >= readyFeedbackBounds.top)
        assertTrue(trackBounds.bottom <= readyFeedbackBounds.bottom)
        composeRule.onNodeWithTag("program-feedback-hint").assertIsDisplayed()

        composeRule.runOnIdle { missing.value = true }

        assertEquals(readyPanelBounds, composeRule.onNodeWithTag("program-panel").getUnclippedBoundsInRoot())
        assertEquals(readyFeedbackBounds, composeRule.onNodeWithTag("program-feedback").getUnclippedBoundsInRoot())
        composeRule.onNodeWithText("番組の紹介は保存されていません。").assertIsDisplayed()
        composeRule.onNodeWithText("詳細な番組情報は保存されていません。").assertIsDisplayed()
    }

    @Test
    fun programDetailLoadingErrorAndRetry_keepBodyAndFeedbackGeometryStable() {
        val request = mutableStateOf(ProgramDetailRequest(programId = 1, loading = true))
        var retries = 0
        composeRule.setContent {
            KomorebiTheme {
                ProgramInfoOverlay(
                    program = testProgram(),
                    timeFormat = "24H",
                    presentation = RecordedProgramPresentation(
                        request = request.value,
                        retry = { retries += 1 }
                    ),
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithText("番組情報を読み込んでいます…").assertIsDisplayed()
        composeRule.onNodeWithText("再読込").assertDoesNotExist()
        val loadingBodyBounds = composeRule.onNodeWithTag("program-body").getUnclippedBoundsInRoot()
        val loadingFeedbackBounds = composeRule.onNodeWithTag("program-feedback").getUnclippedBoundsInRoot()

        composeRule.runOnIdle {
            request.value = ProgramDetailRequest(programId = 1, error = "NETWORK")
        }

        assertEquals(loadingBodyBounds, composeRule.onNodeWithTag("program-body").getUnclippedBoundsInRoot())
        assertEquals(loadingFeedbackBounds, composeRule.onNodeWithTag("program-feedback").getUnclippedBoundsInRoot())
        composeRule.onNodeWithText("番組情報の取得に失敗しました。NETWORK").assertIsDisplayed()
        composeRule.onNodeWithText("再試行").assertIsDisplayed().requestFocus().assertIsFocused().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        composeRule.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun controlsShowCompactTitleAndKeepTimesAndTrackBoundsAcrossPlayingPausedAndSeekingPreview_inBothStyles() {
        val modern = mutableStateOf(true)
        val playing = mutableStateOf(true)
        val seekingPreview = mutableStateOf(false)
        val title = mutableStateOf("番組")
        composeRule.setContent {
            KomorebiTheme {
                controls(
                    modern = modern.value,
                    playing = playing.value,
                    seekingPreview = seekingPreview.value,
                    title = title.value,
                )
            }
        }

        val modernPlaying = controlBounds()
        composeRule.onNodeWithText("番組").assertIsDisplayed()
        val titleBounds = composeRule.onNodeWithTag("recorded-title").getUnclippedBoundsInRoot()
        assertEquals(androidx.compose.ui.unit.Dp(24f), titleBounds.bottom - titleBounds.top)
        composeRule.runOnIdle { title.value = "長い番組タイトル".repeat(30) }
        composeRule.onNodeWithTag("recorded-title").assertIsDisplayed()
        assertEquals(modernPlaying, controlBounds())
        composeRule.runOnIdle {
            playing.value = false
            seekingPreview.value = true
        }
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(modernPlaying, controlBounds())

        composeRule.runOnIdle {
            modern.value = false
            playing.value = true
            seekingPreview.value = false
        }
        composeRule.mainClock.advanceTimeBy(500)
        val legacyPlaying = controlBounds()
        composeRule.runOnIdle { title.value = "" }
        composeRule.onNodeWithText("タイトルなし").assertIsDisplayed()
        assertEquals(legacyPlaying, controlBounds())
        composeRule.runOnIdle {
            playing.value = false
            seekingPreview.value = true
        }
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(legacyPlaying, controlBounds())
    }

    @Test
    fun heldDirectionalSeekUpdatesPreviewWithoutMovingLayoutOrLosingFocus() {
        val state = VideoPlayerState()
        val modern = mutableStateOf(true)
        val identity = mutableStateOf("first")
        val commits = mutableListOf<Long>()
        composeRule.setContent {
            KomorebiTheme {
                RunRecordedDirectionalSeek(state, identity.value, true, 1_800_000L)
                Box(Modifier.testTag("seek-input").onPreviewKeyEvent { event ->
                    state.handleKeyEvent(
                        keyEvent = event, isPiPMode = false, isModern = modern.value,
                        showControls = true, isSubOverlayOpen = false, chapters = emptyList(),
                        canOpenSceneSearch = false, totalDurationMs = 1_800_000L,
                        getCurrentPositionMs = { 120_000L }, performSeek = commits::add,
                        triggerSeekingPreview = {}, onShowControlsChange = {}, onPiPRequested = {},
                        onBackPressed = {}, onSceneSearchToggle = {}, onSettingsMenuToggle = {},
                        onChapterListToggle = {}, onSubMenuToggle = {}, exoPlayerIsPlaying = false,
                        onPause = {}, onPlay = {}, onSkipPreviousChapter = {}, onSkipNextChapter = {},
                    )
                }.focusable()) {
                    controls(modern.value, false, state.directionalSeek.isHolding, seekState = state)
                }
            }
        }
        composeRule.onNodeWithTag("playback-track").requestFocus().assertIsFocused()
        val bounds = controlBounds()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("playback-track").performKeyInput { keyDown(Key.DirectionRight) }
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.runOnIdle {
            assertTrue(state.directionalSeek.previewPositionMs!! > 130_000L)
            assertTrue(commits.isEmpty())
        }
        assertEquals(bounds, controlBounds())
        composeRule.onNodeWithTag("playback-track").assertIsFocused().performKeyInput { keyUp(Key.DirectionRight) }
        composeRule.runOnIdle { assertEquals(1, commits.size); modern.value = false }
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.onNodeWithTag("seek-input").requestFocus()
        val legacyBounds = controlBounds()
        composeRule.onNodeWithTag("seek-input").performKeyInput { keyDown(Key.DirectionLeft) }
        composeRule.mainClock.advanceTimeBy(1_500L)
        assertEquals(legacyBounds, controlBounds())
        composeRule.runOnIdle { identity.value = "second" }
        composeRule.mainClock.advanceTimeBy(32L)
        composeRule.runOnIdle { assertFalse(state.directionalSeek.isHolding) }
        composeRule.onNodeWithTag("seek-input").performKeyInput { keyUp(Key.DirectionLeft) }
        composeRule.runOnIdle { assertEquals(1, commits.size) }
    }

    @Test
    fun obstaclesUseContentWithEightDpMarginAndPreserveGapsInBothStylesAndViewports() {
        val modern = mutableStateOf(false)
        val visible = mutableStateOf(true)
        val width = mutableStateOf(900.dp)
        var obstacles = emptyList<Rect>()
        composeRule.setContent {
            KomorebiTheme {
                Box(Modifier.offset(20.dp, 10.dp).size(width.value, 500.dp)) {
                    controls(modern.value, true, false, isVisible = visible.value,
                        onObstacles = { obstacles = it })
                }
            }
        }
        for (isModern in listOf(false, true)) {
            for (viewport in listOf(900.dp, 800.dp)) {
                composeRule.runOnIdle { modern.value = isModern; width.value = viewport }
                composeRule.mainClock.advanceTimeBy(500)
                val title = composeRule.onNodeWithTag("recorded-title").getUnclippedBoundsInRoot()
                val track = composeRule.onNodeWithTag("playback-track").getUnclippedBoundsInRoot()
                composeRule.runOnIdle {
                    // Test is mdpi: root dp and physical px coincide. The title slot
                    // stays full-width while only the short title is an obstacle.
                    val titleObstacle = obstacles.first { it.top < title.bottom.value && it.bottom > title.top.value }
                    assertEquals(title.left.value - 8f, titleObstacle.left, 0.1f)
                    assertTrue(titleObstacle.width < (title.right.value - title.left.value) / 2)
                    assertTrue(obstacles.none { it.contains(androidx.compose.ui.geometry.Offset(title.right.value - 20f, title.top.value + 10f)) })
                    // Empty upper seek focus area is not a solid obstacle.
                    assertTrue(obstacles.none { it.contains(androidx.compose.ui.geometry.Offset((track.left.value + track.right.value) / 2, track.top.value + 2f)) })
                    assertTrue(obstacles.any { it.left == track.left.value - 8f && it.right == track.right.value + 8f })
                }
                val before = controlBounds()
                composeRule.runOnIdle { visible.value = false }
                composeRule.runOnIdle { assertTrue(obstacles.isEmpty()) }
                composeRule.runOnIdle { visible.value = true }
                composeRule.mainClock.advanceTimeBy(500)
                assertEquals(before, controlBounds())
            }
        }
    }

    @Test
    fun controlsProgress_updatesOnlyTheControlsAndDoesNotPollWhileHidden() {
        val visible = mutableStateOf(false)
        var hostCompositions = 0
        var positionReads = 0
        var bufferedReads = 0
        var sourcePositionMs = 120_000L
        composeRule.setContent {
            hostCompositions++
            KomorebiTheme {
                controls(
                    modern = false,
                    playing = true,
                    seekingPreview = false,
                    isVisible = visible.value,
                    positionProvider = { positionReads++; sourcePositionMs },
                    bufferedProvider = { bufferedReads++; 180_000L },
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(750)
        assertEquals(0, positionReads)
        assertEquals(0, bufferedReads)

        composeRule.runOnIdle { visible.value = true }
        composeRule.waitForIdle()
        val compositionsAfterShowing = hostCompositions
        sourcePositionMs = 122_000L
        composeRule.mainClock.advanceTimeBy(750)

        assertEquals(compositionsAfterShowing, hostCompositions)
        composeRule.onNodeWithText("02:02").assertIsDisplayed()

        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        val positionReadsAfterHide = positionReads
        val bufferedReadsAfterHide = bufferedReads
        val hiddenBounds = controlBounds()
        composeRule.mainClock.advanceTimeBy(750)

        assertEquals(positionReadsAfterHide, positionReads)
        assertEquals(bufferedReadsAfterHide, bufferedReads)
        assertEquals(hiddenBounds, controlBounds())
    }

    @androidx.compose.runtime.Composable
    private fun menu(
        isVisible: Boolean = true,
        hdrSupported: Boolean = false,
        onProgramInfo: () -> Unit = {},
        onCloseMenu: () -> Unit = {},
        quickPrograms: List<RecordedProgram> = emptyList(),
        openQuickVideosInitially: Boolean = false,
        onVideoSelect: (RecordedProgram) -> Unit = {},
        mediaInfo: PlaybackMediaInfo = PlaybackMediaInfo.recorded(testProgram()),
        currentProgram: RecordedProgram? = testProgram(),
        capabilities: PlaybackUiCapabilities = PlaybackUiCapabilities.Recorded,
    ) {
        VideoTopSubMenuUI(
            mediaInfo = mediaInfo,
            currentProgram = currentProgram,
            seriesPrograms = emptyList(),
            quickPrograms = quickPrograms,
            backendType = "KonomiTV",
            konomiIp = "127.0.0.1",
            konomiPort = "7000",
            currentAudioMode = AudioMode.MAIN,
            currentSpeed = 1f,
            isSubtitleEnabled = true,
            subtitleLanguages = emptyList(),
            currentSubtitleLanguageId = 1,
            currentQuality = StreamQuality("1080p", "1080p"),
            isCommentEnabled = false,
            isLCropEnabled = false,
            cmSkipMode = CmSkipMode.OFF,
            hdrRenderMode = "None",
            isHdrRenderModeSupported = hdrSupported,
            isDataBroadcastingAvailable = false,
            isDataBroadcastingActive = false,
            availableQualities = listOf(StreamQuality("1080p", "1080p")),
            focusRequester = FocusRequester(),
            onAudioToggle = {},
            onSpeedToggle = {},
            onProgramInfo = onProgramInfo,
            onSubtitleToggle = {},
            onSubtitleLanguageToggle = {},
            onQualitySelect = {},
            onCommentToggle = {},
            onLCropToggle = {},
            onCmSkipModeToggle = {},
            onHdrRenderModeToggle = {},
            onDataBroadcastingToggle = {},
            onVideoSelect = onVideoSelect,
            openQuickVideosInitially = openQuickVideosInitially,
            isVisible = isVisible,
            onCloseMenu = onCloseMenu,
            capabilities = capabilities,
        )
    }

    @androidx.compose.runtime.Composable
    private fun controls(
        modern: Boolean,
        playing: Boolean,
        seekingPreview: Boolean,
        isVisible: Boolean = true,
        positionProvider: () -> Long = { 120_000L },
        bufferedProvider: () -> Long = { 180_000L },
        title: String = "番組",
        onObstacles: (List<Rect>) -> Unit = {},
        seekState: VideoPlayerState? = null,
    ) {
        PlayerControls(
            mediaInfo = PlaybackMediaInfo.recorded(testProgram(title)),
            timeFormat = "24H",
            allComments = emptyList(),
            tiledThumbnailUrl = null,
            isVisible = isVisible,
            isSeekingPreviewVisible = seekingPreview,
            isModernUi = modern,
            isPlaying = playing,
            hasChapters = false,
            initialPositionMs = 120_000L,
            totalDurationMs = 1_800_000L,
            initialBufferedPositionMs = 180_000L,
            displayPositionMsProvider = positionProvider,
            displayBufferedPositionMsProvider = bufferedProvider,
            controlsFocusRequester = remember { FocusRequester() },
            seekPreviewPositionMs = { seekState?.directionalSeek?.previewPositionMs },
            onSeekBarFocusChanged = {
                if (seekState?.isSeekBarFocused == true && !it) seekState.directionalSeek.cancel()
                seekState?.isSeekBarFocused = it
            },
            onPlayPauseToggle = {},
            onSeekBack = {},
            onSeekForward = {},
            onChapterListToggle = {},
            onInfoToggle = {},
            onSettingsToggle = {},
            onAvoidanceObstaclesChanged = onObstacles,
        )
    }

    private fun controlBounds() = listOf(
        composeRule.onNodeWithTag("recorded-title").getUnclippedBoundsInRoot(),
        composeRule.onNodeWithTag("recorded-controls").getUnclippedBoundsInRoot(),
        composeRule.onNodeWithTag("playback-time").getUnclippedBoundsInRoot(),
        composeRule.onNodeWithTag("playback-duration").getUnclippedBoundsInRoot(),
        composeRule.onNodeWithTag("playback-track").getUnclippedBoundsInRoot()
    )

    private fun testProgram(title: String = "番組") = RecordedProgram(
        id = 1,
        title = title,
        description = "説明",
        startTime = "2026-08-10T13:05:00+09:00",
        endTime = "2026-08-10T13:35:00+09:00",
        duration = 1_800.0,
        isPartiallyRecorded = false,
        channel = RecordedChannel("1", displayChannelId = "GR011", type = "GR", name = "NHK総合", channelNumber = "011"),
        recordedVideo = RecordedVideo(
            id = 1,
            status = "Recorded",
            filePath = "/recorded.ts",
            duration = 1_800.0,
            containerFormat = "MPEG-TS",
            videoCodec = "H.264",
            audioCodec = "AAC"
        )
    )
}
