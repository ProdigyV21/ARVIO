package javax.inject

@Target(AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.SOURCE) annotation class Inject
@Retention(AnnotationRetention.SOURCE) annotation class Singleton
@Retention(AnnotationRetention.SOURCE) annotation class Named(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class Qualifier
fun interface Provider<T> { fun get(): T }
