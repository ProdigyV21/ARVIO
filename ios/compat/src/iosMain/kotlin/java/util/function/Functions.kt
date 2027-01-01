package java.util.function

fun interface Consumer<T> { fun accept(t: T) }
fun interface BiConsumer<T, U> { fun accept(t: T, u: U) }
fun interface Supplier<T> { fun get(): T }
fun interface Function<T, R> { fun apply(t: T): R }
fun interface Predicate<T> { fun test(t: T): Boolean }
fun interface BooleanSupplier { fun getAsBoolean(): Boolean }
fun interface IntConsumer { fun accept(v: Int) }
