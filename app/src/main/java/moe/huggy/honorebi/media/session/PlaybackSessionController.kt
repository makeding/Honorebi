package moe.huggy.honorebi.media.session

import com.beeregg2001.komorebi.media.session.PlaybackTarget

/** One root host at a time. A surface attachment is not a playback owner. */
class PlaybackSessionController {
    private var beforeRemoval: ((PlaybackTarget) -> Unit)? = null

    internal fun registerBeforePlayerRemoval(action: (PlaybackTarget) -> Unit): () -> Unit {
        beforeRemoval = action
        return { if (beforeRemoval === action) beforeRemoval = null }
    }

    internal fun release(target: PlaybackTarget) {
        val action = beforeRemoval ?: return
        beforeRemoval = null
        action(target)
    }

    /** Target changes can precede host disposal. Both paths close the same resource once. */
    fun bind(close: () -> Unit): () -> Unit {
        var active = true
        fun finish() {
            if (!active) return
            active = false
            close()
        }
        val unregister = registerBeforePlayerRemoval { finish() }
        return {
            unregister()
            finish()
        }
    }
}
