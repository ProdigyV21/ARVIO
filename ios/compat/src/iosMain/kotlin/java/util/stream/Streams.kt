package java.util.stream

class IntStream(private val l: List<Int>) {
    fun toArray(): IntArray = l.toIntArray()
    fun iterator(): Iterator<Int> = l.iterator()
    fun count(): Long = l.size.toLong()
    fun anyMatch(p: (Int) -> Boolean) = l.any(p)
    fun allMatch(p: (Int) -> Boolean) = l.all(p)
    fun noneMatch(p: (Int) -> Boolean) = l.none(p)
    fun filter(p: (Int) -> Boolean) = IntStream(l.filter(p))
    fun forEach(f: (Int) -> Unit) = l.forEach(f)
    fun map(f: (Int) -> Int) = IntStream(l.map(f))
    fun sum() = l.sum()
    fun limit(n: Long) = IntStream(l.take(n.toInt()))
}
