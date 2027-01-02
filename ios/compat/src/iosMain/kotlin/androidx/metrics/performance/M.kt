package androidx.metrics.performance
class FrameData(val frameStartNanos: Long, val frameDurationUiNanos: Long, val isJank: Boolean, val states: List<Any>)
class JankStats { var isTrackingEnabled = false; companion object { fun createAndTrack(w: android.view.Window, l: (FrameData) -> Unit) = JankStats() } }
class PerformanceMetricsState { fun putState(k: String, v: String) {}; fun removeState(k: String) {}; class Holder { val state: PerformanceMetricsState? = null }; companion object { fun getHolderForHierarchy(v: android.view.View) = Holder() } }
