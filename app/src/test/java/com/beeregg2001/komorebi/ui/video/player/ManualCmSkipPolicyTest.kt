package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ChapterInfo
import com.beeregg2001.komorebi.data.model.CmSkipMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualCmSkipPolicyTest {
    private val cm = ChapterInfo(startTimeMs = 10_000L, endTimeMs = 25_000L, isCm = true)

    @Test
    fun manualWindowIncludesStartAndLastMillisecond() {
        assertEquals(25_000L, manualCmSkipTargetMs(CmSkipMode.MANUAL, 10_000L, listOf(cm)))
        assertEquals(25_000L, manualCmSkipTargetMs(CmSkipMode.MANUAL, 19_999L, listOf(cm)))
    }

    @Test
    fun manualWindowEndsAtTenSeconds() {
        assertNull(manualCmSkipTargetMs(CmSkipMode.MANUAL, 20_000L, listOf(cm)))
    }

    @Test
    fun restartedPromptCanRemainAvailableForTheRestOfTheCmChapter() {
        assertEquals(25_000L, manualCmSkipChapterTargetMs(CmSkipMode.MANUAL, 20_000L, listOf(cm)))
        assertNull(manualCmSkipChapterTargetMs(CmSkipMode.MANUAL, 25_000L, listOf(cm)))
        assertNull(manualCmSkipChapterTargetMs(CmSkipMode.OFF, 20_000L, listOf(cm)))
    }

    @Test
    fun onlyNonConfirmKeyDownDismissesAnActivePrompt() {
        assertEquals(
            true,
            shouldDismissManualCmSkipPrompt(
                android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                isActionDown = true,
                promptActive = true
            )
        )
        assertEquals(
            true,
            shouldDismissManualCmSkipPrompt(
                android.view.KeyEvent.KEYCODE_BACK,
                isActionDown = true,
                promptActive = true
            )
        )
        assertEquals(
            false,
            shouldDismissManualCmSkipPrompt(
                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                isActionDown = true,
                promptActive = true
            )
        )
        assertEquals(
            false,
            shouldDismissManualCmSkipPrompt(
                android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                isActionDown = false,
                promptActive = true
            )
        )
        assertEquals(
            false,
            shouldDismissManualCmSkipPrompt(
                android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                isActionDown = true,
                promptActive = false
            )
        )
    }

    @Test
    fun shortCmWindowNeverExtendsIntoMainProgram() {
        val shortCm = ChapterInfo(startTimeMs = 10_000L, endTimeMs = 12_000L, isCm = true)

        assertEquals(12_000L, manualCmSkipTargetMs(CmSkipMode.MANUAL, 11_999L, listOf(shortCm)))
        assertNull(manualCmSkipTargetMs(CmSkipMode.MANUAL, 12_000L, listOf(shortCm)))
    }

    @Test
    fun otherModesNonCmAndBlockedInteractionsHaveNoTarget() {
        val mainProgram = ChapterInfo(startTimeMs = 10_000L, endTimeMs = 25_000L, isCm = false)

        assertNull(manualCmSkipTargetMs(CmSkipMode.OFF, 10_000L, listOf(cm)))
        assertNull(manualCmSkipTargetMs(CmSkipMode.AUTO, 10_000L, listOf(cm)))
        assertNull(manualCmSkipTargetMs(CmSkipMode.MANUAL, 10_000L, listOf(mainProgram)))
        assertNull(
            manualCmSkipTargetMs(
                CmSkipMode.MANUAL,
                10_000L,
                listOf(cm),
                interactionBlocked = true
            )
        )
    }
}
