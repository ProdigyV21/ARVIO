package io.ktor.server.routing
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.Application
class Context internal constructor(internal val c: ApplicationCall)
class Routing internal constructor() { internal val list = ArrayList<Pair<String, suspend Context.() -> Unit>>() }
fun Application.routing(f: Routing.() -> Unit) { routes.f() }
fun Routing.get(path: String, body: suspend Context.() -> Unit) { list.add(path to body) }
