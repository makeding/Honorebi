package com.beeregg2001.komorebi.data.smb

import androidx.annotation.Keep

@Keep
data class SmbServer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val ip: String,
    val port: String,
    val user: String,
    val password: String,
    val isShared: Boolean? = null,
    val ownerProfileId: String? = null,
) {
    val effectiveShared: Boolean
        get() = isShared != false

    fun isVisibleTo(profileId: String): Boolean =
        effectiveShared || ownerProfileId == profileId
}
