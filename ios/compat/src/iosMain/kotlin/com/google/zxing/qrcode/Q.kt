@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.google.zxing.qrcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.common.BitMatrix
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreImage.*
import platform.Foundation.*

/** QR codes, made by iOS. Laid out like zxing: whole pixels per block and four blocks of white around it. */
class QRCodeWriter {
    fun encode(s: String, f: BarcodeFormat, w: Int, h: Int, hints: Map<*, *>? = null): BitMatrix {
        require(s.isNotEmpty()) { "Found empty contents" }
        val c = CIFilter.filterWithName("CIQRCodeGenerator")!!; c.setValue(NSString.create(string = s).dataUsingEncoding(NSUTF8StringEncoding), forKey = "inputMessage"); c.setValue("L", forKey = "inputCorrectionLevel")
        val i = c.outputImage ?: throw IllegalArgumentException("Data too big"); val n = i.extent.useContents { size.width.toInt() }; val px = ByteArray(n * n * 4)
        px.usePinned { CIContext().render(i, it.addressOf(0), (n * 4).toLong(), i.extent, kCIFormatRGBA8, null) }
        fun dark(x: Int, y: Int) = x in 0 until n && y in 0 until n && px[(y * n + x) * 4].toInt() and 255 < 128
        var a = 0; while (a < n && (0 until n).none { dark(a, it) }) a++; val m = n - 2 * a; val q = m + 8; val ow = maxOf(w, q); val oh = maxOf(h, q); val k = minOf(ow / q, oh / q); val l = (ow - m * k) / 2; val t = (oh - m * k) / 2
        return BitMatrix(ow, oh) { x, y -> x >= l && y >= t && (x - l) / k < m && (y - t) / k < m && dark(a + (x - l) / k, a + (y - t) / k) }
    }
}
