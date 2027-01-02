package androidx.profileinstaller
/** An iOS app is compiled completely before it is installed. */
object ProfileVerifier { class CompilationStatus { val isCompiledWithProfile = true; fun hasProfileEnqueuedForCompilation() = false; val profileInstallResultCode = 1; companion object { const val RESULT_CODE_NO_PROFILE = 0; const val RESULT_CODE_COMPILED_WITH_PROFILE = 1 } }; fun writeProfileVerification(c: android.content.Context) = CompilationStatus() }
