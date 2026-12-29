package moe.huggy.honorebi.data

data class BackendCapabilities(
    val backend: String,
    val primary: Boolean,
    val jellyfin: Boolean,
    val smb: Boolean,
    val honomi: Boolean,
) {
    val guide get() = primary && backend != "TIF"
    val live get() = guide || jellyfin
    val recordings get() = guide && (backend != "MIRAKURUN_ONLY" || honomi)
    val reservations get() = recordings
    val extras get() = primary && backend == "KONOMITV"
    val library get() = jellyfin || smb
}
