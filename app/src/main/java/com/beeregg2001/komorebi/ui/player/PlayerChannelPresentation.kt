package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.data.model.Channel
import android.content.Context
import com.beeregg2001.komorebi.R
/** Channel-number prefix shared by live and recorded presentation. */
fun formatChannelType(context: Context, type: String): String = when (type.uppercase()) {
    "GR" -> context.getString(R.string.player_terrestrial)
    "BS" -> "BS"
    "CS" -> "CS"
    else -> type
}

/** IPTV has no broadcast channel number; do not invent a label or separator. */
fun liveChannelNumberLabel(context: Context, channel: Channel): String? =
    if (channel.type.equals("IPTV", ignoreCase = true) || channel.supportsLiveStreamSession()) null
    else "${formatChannelType(context, channel.type)}${channel.channelNumber}"

fun liveChannelTitle(context: Context, channel: Channel): String =
    liveChannelNumberLabel(context, channel)?.let { "$it  ${channel.name}" } ?: channel.name
