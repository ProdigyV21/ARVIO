package org.drinkless.tdlib

import arvio.compat.host.Hosts
import org.json.JSONObject

class Client private constructor(private val id: Int, private val updates: ResultHandler?) {
    fun interface ResultHandler { fun onResult(o: TdApi.Object) }
    fun interface ExceptionHandler { fun onException(e: Throwable) }
    fun send(query: TdApi.Function<*>, handler: ResultHandler?) { val n = synchronized(all) { val k = ++count; if (handler != null) waiting[k] = handler; k }; host().send(id, text(query).put("@extra", n).toString()) }
    fun send(query: TdApi.Function<*>, handler: ResultHandler?, error: ExceptionHandler?) = send(query, handler)
    companion object {
        private val all = HashMap<Int, Client>(); private val waiting = HashMap<Long, ResultHandler>(); private var count = 0L; private var running = false
        private fun host() = Hosts.telegram ?: throw UnsatisfiedLinkError("No Telegram library")
        private fun text(q: TdApi.Function<*>) = q.json.put("@type", q.type)
        fun execute(query: TdApi.Function<*>): TdApi.Object = host().execute(text(query).toString())?.let { read(JSONObject(it)) } ?: TdApi.Ok()
        fun create(update: ResultHandler?, updateError: ExceptionHandler?, error: ExceptionHandler?): Client { val c = Client(host().create(), update); synchronized(all) { all[c.id] = c; if (!running) { running = true; Thread({ listen() }, "TDLib").start() } }; c.send(TdApi.GetMe(), null); return c }
        private fun listen() { while (true) { val s = host().receive(10.0) ?: continue; try { val o = JSONObject(s); val c = synchronized(all) { all[o.optInt("@client_id")] }; val n = o.optLong("@extra", -1); val h = if (n >= 0) synchronized(all) { waiting.remove(n) } else c?.updates; h?.onResult(read(o)) } catch (e: Exception) { android.util.Log.e("TDLib", "answer", e) } } }
    }
}
