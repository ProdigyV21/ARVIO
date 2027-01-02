package com.google.zxing.common
class BitMatrix internal constructor(val width: Int, val height: Int, private val on: (Int, Int) -> Boolean) { operator fun get(x: Int, y: Int) = on(x, y) }
