package io.github.jan.supabase.postgrest.query
class Columns internal constructor(val value: String) { companion object { val ALL = Columns("*"); fun list(vararg c: String) = Columns(c.joinToString(",")); fun raw(s: String) = Columns(s) } }
