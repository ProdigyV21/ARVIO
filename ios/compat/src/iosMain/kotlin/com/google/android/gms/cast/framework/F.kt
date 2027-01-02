@file:Suppress("unused", "UNUSED_PARAMETER")
package com.google.android.gms.cast.framework
import android.content.Context
import com.google.android.gms.cast.*
import com.google.android.gms.tasks.Task
import java.util.concurrent.Executor

interface SessionManagerListener<T> { fun onSessionStarting(session: T); fun onSessionStarted(session: T, sessionId: String); fun onSessionStartFailed(session: T, error: Int); fun onSessionEnding(session: T); fun onSessionEnded(session: T, error: Int); fun onSessionResuming(session: T, sessionId: String); fun onSessionResumed(session: T, wasSuspended: Boolean); fun onSessionResumeFailed(session: T, error: Int); fun onSessionSuspended(session: T, reason: Int) }
class RemoteMediaClient internal constructor(private val l: CastLink) { fun load(q: MediaLoadRequestData) = l.load(q); fun play() = l.command("PLAY"); fun pause() = l.command("PAUSE"); fun stop() = l.command("STOP"); fun seek(o: MediaSeekOptions) = l.seek(o.at); val approximateStreamPosition get() = l.position; val isPlaying get() = l.playing; val mediaInfo: MediaInfo? get() = MediaInfo("", "", 1, null, l.length) }
class CastSession internal constructor(val castDevice: CastDevice?, m: SessionManager) { internal val link = CastLink(this, m, castDevice!!); val remoteMediaClient: RemoteMediaClient? = RemoteMediaClient(link); var isConnected = false; internal set }
class SessionManager internal constructor() { private val l = ArrayList<SessionManagerListener<CastSession>>(); var currentCastSession: CastSession? = null; private set; private var opening: CastSession? = null
    fun addSessionManagerListener(x: SessionManagerListener<CastSession>, c: Class<CastSession>) { l.add(x) }; fun removeSessionManagerListener(x: SessionManagerListener<CastSession>, c: Class<CastSession>) { l.remove(x) }
    fun endCurrentSession(stop: Boolean) { (currentCastSession ?: opening)?.let { s -> l.toList().forEach { it.onSessionEnding(s) }; s.link.stop(stop) } }
    internal fun open(d: CastDevice) { (currentCastSession ?: opening)?.let { if (it.castDevice?.host == d.host) return; it.link.stop(true) }; val s = CastSession(d, this); opening = s; l.toList().forEach { it.onSessionStarting(s) }; s.link.start() }
    internal fun started(s: CastSession, id: String) { opening = null; currentCastSession = s; s.isConnected = true; l.toList().forEach { it.onSessionStarted(s, id) } }
    internal fun ended(s: CastSession, was: Boolean, e: Int) { s.isConnected = false; if (currentCastSession === s) currentCastSession = null; if (opening === s) opening = null; l.toList().forEach { if (was) it.onSessionEnded(s, e) else it.onSessionStartFailed(s, e) } } }
class CastContext private constructor() { val sessionManager = SessionManager(); companion object { internal val one by lazy { CastContext() }; fun getSharedInstance(c: Context, e: Executor): Task<CastContext> = Task(one, null); fun getSharedInstance(c: Context): CastContext = one } }
