package androidx.media3.exoplayer.source

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec

class LoadEventInfo(val dataSpec: DataSpec, val uri: android.net.Uri = dataSpec.uri, val bytesLoaded: Long = 0, val loadTaskId: Long = next++, val loadDurationMs: Long = 0) { private companion object { var next = 1L } }
class MediaLoadData(val dataType: Int = C.DATA_TYPE_MEDIA, val trackType: Int = C.TRACK_TYPE_DEFAULT)
