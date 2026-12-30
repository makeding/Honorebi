package moe.huggy.honorebi.ui.mobile

import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.Program
import org.junit.Assert.assertEquals
import org.junit.Test

class MobileChannelMergeTest {
    private fun program(
        title: String,
        start: String = "2026-12-30T17:30:00+09:00",
        end: String = "2026-12-30T22:00:00+09:00",
    ) = Program(
        id = "p-$title",
        title = title,
        description = "",
        detail = null,
        startTime = start,
        endTime = end,
        duration = 16200,
        genres = null,
    )

    private fun channel(
        id: String,
        name: String,
        type: String = "GR",
        program: Program? = null,
        regions: List<String>? = null,
        force: Int? = null,
        viewers: Int? = null,
    ) = Channel(
        id = id,
        displayChannelId = id,
        name = name,
        channelNumber = "041",
        type = type,
        isWatchable = true,
        isDisplay = true,
        programPresent = program,
        programFollowing = null,
        jikkyoForce = force,
        viewerCount = viewers,
        terrestrialRegions = regions,
    )

    @Test
    fun mergesTerrestrialChannelsAiringSameProgramAndPrefersKansaiRepresentative() {
        val tbs = channel(
            id = "gr-tbs",
            name = "TBS",
            type = "GR-Alt",
            program = program("第68回 輝く！日本レコード大賞[字][デ]"),
            regions = listOf("東京都"),
            force = 269,
            viewers = 2,
        )
        val mbs = channel(
            id = "gr-mbs",
            name = "MBS",
            type = "GR",
            program = program("第68回 輝く!日本レコード大賞[字]"),
            regions = listOf("大阪府"),
            force = 269,
            viewers = 3,
        )

        val merged = buildMergedLiveChannels(listOf(tbs, mbs))
        assertEquals(1, merged.size)
        assertEquals("gr-mbs", merged[0].representative.id)
        assertEquals(listOf("gr-tbs"), merged[0].alternateChannels.map { it.id })
        assertEquals(269, merged[0].jikkyoForce)
        assertEquals(5, merged[0].viewerCount)
    }

    @Test
    fun doesNotMergeNonTerrestrialChannels() {
        val bs1 = channel("bs1", "BS1", type = "BS", program = program("ニュース"))
        val bs2 = channel("bs2", "BS2", type = "BS", program = program("ニュース"))

        val merged = buildMergedLiveChannels(listOf(bs1, bs2))
        assertEquals(2, merged.size)
    }
}
