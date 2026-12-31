package com.beeregg2001.komorebi.data.jikkyo

import com.beeregg2001.komorebi.data.model.Channel

// NHK 総合と同時放送する BSP4K・BS8K だけ、通常の実況先を総合に切り替える。
internal fun isKouhakuSimulcast(networkId: Int?, serviceId: Int?, title: String?): Boolean =
    networkId == 11 && (serviceId == 101 || serviceId == 102) && title?.contains("紅白歌合戦") == true

internal val Channel.isKouhakuSimulcast: Boolean
    get() = isKouhakuSimulcast(networkId?.toInt(), serviceId?.toInt(), programPresent?.title)
