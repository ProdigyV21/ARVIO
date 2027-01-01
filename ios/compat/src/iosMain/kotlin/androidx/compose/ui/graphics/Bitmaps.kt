package androidx.compose.ui.graphics

import android.graphics.Bitmap

fun Bitmap.asImageBitmap(): ImageBitmap = sk.asComposeImageBitmap()
fun ImageBitmap.asAndroidBitmap(): Bitmap = Bitmap.of(asSkiaBitmap())
