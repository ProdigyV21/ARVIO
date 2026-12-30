package com.arflix.tv.ui.screens.player.dubbing

/** Gives everybody in the film a voice of their own, and the same one in every scene. */
internal class DubCast(private val actors: Map<DubVoice, List<String>>) {
    class Role(val name: String, val voice: DubVoice, val actor: String) {
        /** When this role was heard last, counted in lines. */
        var heard = 0L
    }

    private val roles = LinkedHashMap<String, Role>()
    private var lines = 0L

    /** Everybody heard so far, the latest first. */
    fun latest(count: Int): List<Role> = roles.values.sortedByDescending { it.heard }.take(count)

    fun actorFor(line: DubLine): String {
        val role = roles.getOrPut("${line.speaker.lowercase()}/${line.voice}") { Role(line.speaker, line.voice, choose(line)) }
        role.heard = ++lines
        return role.actor
    }

    fun clear() {
        roles.clear()
        lines = 0
    }

    /** By name, so that a film that is dubbed in parts keeps its voices; but never one that was just heard. */
    private fun choose(line: DubLine): String {
        val actors = actors.getValue(line.voice)
        val heard = roles.values.groupBy { it.actor }.mapValues { (_, same) -> same.maxOf { it.heard } }
        val first = Math.floorMod(line.speaker.lowercase().hashCode(), actors.size)
        val inOrder = actors.indices.map { actors[(first + it) % actors.size] }
        return inOrder.firstOrNull { it !in heard } ?: inOrder.minBy { heard.getValue(it) }
    }
}
