@file:Suppress("unused", "UNUSED_PARAMETER")
package com.google.android.gms.tasks
import java.util.concurrent.Executor
class Task<T> internal constructor(private val r: T?, private val e: Exception?) { val isSuccessful get() = e == null; val result: T get() = r as T
    fun addOnSuccessListener(x: Executor, f: (T) -> Unit) = apply { if (e == null) x.execute { f(r as T) } }; fun addOnSuccessListener(f: (T) -> Unit) = apply { if (e == null) f(r as T) }; fun addOnFailureListener(x: Executor, f: (Exception) -> Unit) = apply { if (e != null) x.execute { f(e) } }; fun addOnFailureListener(f: (Exception) -> Unit) = apply { if (e != null) f(e) } }
