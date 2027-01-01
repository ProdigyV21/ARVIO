package android.text.method
interface TransformationMethod
class PasswordTransformationMethod private constructor() : TransformationMethod { companion object { private val i = PasswordTransformationMethod(); fun getInstance() = i } }
