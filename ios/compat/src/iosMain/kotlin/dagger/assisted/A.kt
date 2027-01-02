package dagger.assisted
@Target(AnnotationTarget.CONSTRUCTOR) annotation class AssistedInject
annotation class Assisted(val value: String = "")
annotation class AssistedFactory
