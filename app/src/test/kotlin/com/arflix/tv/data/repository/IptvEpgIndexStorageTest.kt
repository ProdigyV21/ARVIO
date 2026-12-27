package com.arflix.tv.data.repository

import android.app.Application
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class IptvEpgIndexStorageTest {
    @Test fun deletingSourcesShrinksTheFile() {
        val app = RuntimeEnvironment.getApplication()
        val index = IptvEpgIndex(app, "storage-shrink-test.db")
        try {
            val now = System.currentTimeMillis()
            val description = "x".repeat(190)
            for (source in listOf("p1|sig", "p2|sig")) {
                val nowNext = (0 until 3_000).associate { channel ->
                    "ch$channel" to IptvNowNext(
                        now = IptvProgram("Show $channel", description = description, startUtcMillis = now - 60_000, endUtcMillis = now + 60_000),
                        upcoming = (1..8).map { slot ->
                            IptvProgram("Next $slot", description = description,
                                startUtcMillis = now + slot * 3_600_000L, endUtcMillis = now + (slot + 1) * 3_600_000L)
                        },
                    )
                }
                index.replaceAll(source, nowNext, now)
            }
            assertEquals(setOf("p1|sig", "p2|sig"), index.sourceUpdatedTimes().keys)
            val before = index.fileBytes()
            index.deleteSource("p2|sig")
            // This fixture frees less than the automatic trigger, so force the compaction.
            index.compact(force = true)
            val after = index.fileBytes()
            assertTrue("expected the file to shrink: before=$before after=$after", after < before * 3 / 4)
            assertEquals(setOf("p1|sig"), index.sourceUpdatedTimes().keys)

            index.clearAll()
            assertTrue(index.sourceUpdatedTimes().isEmpty())
            assertTrue("cleared file still ${index.fileBytes()}", index.fileBytes() < before / 4)
        } finally {
            index.close()
        }
    }

    @Test fun aNewListTakesTheGuideAroundNowOfTheSourcesThatStay() {
        val index = IptvEpgIndex(RuntimeEnvironment.getApplication(), "carry-over-test.db")
        try {
            val now = System.currentTimeMillis()
            val hour = 3_600_000L
            fun guide(title: String) = IptvNowNext(
                now = IptvProgram(title, startUtcMillis = now - hour, endUtcMillis = now + hour),
                upcoming = listOf(IptvProgram("$title tomorrow", startUtcMillis = now + 24 * hour, endUtcMillis = now + 25 * hour)),
            )
            index.replaceAll("shared|old", mapOf("list_a:1" to guide("A"), "list_b:1" to guide("B")), now)
            index.replaceChannels("shared|old", mapOf("@xml:feed:c" to guide("C")), now, mapOf("@xml:feed:c" to listOf("list_b:2")))
            index.markFullRefreshComplete("shared|old", now)

            index.carryOver("shared|old", "shared|new", setOf("list_b:"), now)
            val moved = index.loadNowNext("shared|new", setOf("list_a:1", "list_b:1", "list_b:2"), futureWindowMs = 48 * hour)
            assertEquals(mapOf("list_b:1" to "B", "list_b:2" to "C"), moved.mapValues { it.value.now?.title })
            assertTrue("only the hours around now", moved.values.all { it.next == null })
            assertEquals("the whole guide is still to be loaded", 0L, index.fullRefreshAtMs("shared|new"))
        } finally {
            index.close()
        }
    }
}
