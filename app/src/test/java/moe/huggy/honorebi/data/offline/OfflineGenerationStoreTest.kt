package moe.huggy.honorebi.data.offline

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OfflineGenerationStoreTest {
    @Test fun removesOnlyUnreferencedGenerations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = OfflineGenerationStore(context)
        val (keptId, kept) = store.create()
        val (_, orphan) = store.create()
        val other = kept.parentFile!!.resolve("other-data")
        check(other.mkdir())

        store.removeUnreferenced(setOf(keptId))

        assertTrue(kept.isDirectory)
        assertFalse(orphan.exists())
        assertTrue(other.isDirectory)
    }
}
