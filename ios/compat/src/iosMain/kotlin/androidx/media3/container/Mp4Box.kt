package androidx.media3.container

import androidx.media3.common.util.ParsableByteArray

/** Parts of an MP4 file: a box that holds boxes, or one with data. */
open class Mp4Box(val type: Int) {
    class ContainerBox(type: Int, val endPosition: Long) : Mp4Box(type) {
        val leafChildren = ArrayList<LeafBox>(); val containerChildren = ArrayList<ContainerBox>()
        fun add(b: LeafBox) { leafChildren.add(b) }
        fun add(b: ContainerBox) { containerChildren.add(b) }
        fun leaf(t: Int) = leafChildren.firstOrNull { it.type == t }
        fun box(t: Int) = containerChildren.firstOrNull { it.type == t }
    }
    /** [data] holds the whole box, its header too. */
    class LeafBox(type: Int, val data: ParsableByteArray) : Mp4Box(type)
    companion object {
        const val TYPE_moov = 0x6d6f6f76
        const val TYPE_mvex = 0x6d766578
        const val TYPE_mvhd = 0x6d766864
        const val TYPE_trak = 0x7472616b
        const val TYPE_mdia = 0x6d646961
        const val TYPE_minf = 0x6d696e66
        const val TYPE_stbl = 0x7374626c
        const val TYPE_edts = 0x65647473
        const val TYPE_tkhd = 0x746b6864
        const val TYPE_mdhd = 0x6d646864
        const val TYPE_hdlr = 0x68646c72
        const val TYPE_stsd = 0x73747364
        const val TYPE_stts = 0x73747473
        const val TYPE_ctts = 0x63747473
        const val TYPE_stsc = 0x73747363
        const val TYPE_stsz = 0x7374737a
        const val TYPE_stz2 = 0x73747a32
        const val TYPE_stco = 0x7374636f
        const val TYPE_co64 = 0x636f3634
        const val TYPE_stss = 0x73747373
        const val TYPE_elst = 0x656c7374
    }
}
