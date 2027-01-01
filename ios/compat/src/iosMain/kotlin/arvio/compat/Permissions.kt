package arvio.compat

import android.Manifest
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted

/** Android's permissions as the questions iOS asks. What iOS does not ask about is allowed. */
internal object Permissions {
    fun has(p: String): Boolean = when (p) { Manifest.permission.RECORD_AUDIO -> AVAudioSession.sharedInstance().recordPermission == AVAudioSessionRecordPermissionGranted; Manifest.permission.POST_NOTIFICATIONS -> android.app.NotificationManager.allowed; else -> true }
    fun ask(p: String, done: (Boolean) -> Unit) = when (p) { Manifest.permission.RECORD_AUDIO -> AVAudioSession.sharedInstance().requestRecordPermission { done(it) }; Manifest.permission.POST_NOTIFICATIONS -> android.app.NotificationManager.ask(done); else -> done(true) }
}
