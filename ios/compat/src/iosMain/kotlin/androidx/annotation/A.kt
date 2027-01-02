package androidx.annotation
/** Android's own version of Kotlin's OptIn: nothing to check here. */
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FILE, AnnotationTarget.TYPEALIAS) annotation class OptIn(vararg val markerClass: kotlin.reflect.KClass<*>)
@Retention(AnnotationRetention.SOURCE) @Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER, AnnotationTarget.FILE, AnnotationTarget.FIELD) annotation class RequiresApi(val value: Int = 1, val api: Int = 1)
@Retention(AnnotationRetention.SOURCE) annotation class StringRes
@Retention(AnnotationRetention.SOURCE) annotation class DrawableRes
@Retention(AnnotationRetention.SOURCE) annotation class FontRes
@Retention(AnnotationRetention.SOURCE) annotation class Keep
@Retention(AnnotationRetention.SOURCE) annotation class MainThread
@Retention(AnnotationRetention.SOURCE) annotation class VisibleForTesting(val otherwise: Int = 2)
