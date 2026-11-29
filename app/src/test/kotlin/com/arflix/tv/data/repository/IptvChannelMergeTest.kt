package com.arflix.tv.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IptvChannelMergeTest {

    private data class Row(val source: String, val epgId: String?, val tvgName: String? = null)

    private fun primaries(vararg rows: Row): List<Int> =
        IptvChannelMerge.primaryIndices(rows.toList(), { it.source }, { IptvChannelMerge.key(it.epgId, it.tvgName) }).toList()

    @Test
    fun laterSourceCopyMergesIntoFirstSource() {
        val result = primaries(
            Row("a", "NPO1.nl"),
            Row("a", "RTL4.nl"),
            Row("b", "npo1.nl "),
            Row("c", "NPO1.NL"),
            Row("b", "SBS6.nl"),
        )
        assertThat(result).containsExactly(-1, -1, 0, 0, -1).inOrder()
    }

    @Test
    fun rowsOfOneSourceStaySeparate() {
        // A provider's own HD/SD/backup rows are never hidden, also not behind another source.
        val result = primaries(
            Row("a", "NPO1.nl"),
            Row("a", "NPO1.nl"),
            Row("b", "NPO1.nl"),
            Row("b", "NPO1.nl"),
        )
        assertThat(result).containsExactly(-1, -1, 0, 0).inOrder()
    }

    @Test
    fun firstSourceInOrderOwnsTheChannel() {
        val result = primaries(Row("b", "ESPN.us"), Row("a", "ESPN.us"))
        assertThat(result).containsExactly(-1, 0).inOrder()
    }

    @Test
    fun tvgNameIsUsedWithoutGuideId() {
        val result = primaries(Row("a", null, "BBC One"), Row("b", "", "bbc one"))
        assertThat(result).containsExactly(-1, 0).inOrder()
    }

    @Test
    fun channelsWithoutIdentityOrWithPlaceholderIdsNeverMerge() {
        val result = primaries(
            Row("a", null, null),
            Row("b", null, null),
            Row("a", "none"),
            Row("b", "None"),
            Row("a", "0"),
            Row("b", "0"),
        )
        assertThat(result).containsExactly(-1, -1, -1, -1, -1, -1).inOrder()
        assertThat(IptvChannelMerge.key("dummy", "Discovery")).isEqualTo("discovery")
    }
}
