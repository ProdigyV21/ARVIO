@file:Suppress("unused", "UNCHECKED_CAST")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package androidx.activity.result.contract

import android.content.Links
import android.net.Uri
import java.io.File
import platform.Foundation.*
import platform.PhotosUI.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.*
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

abstract class ActivityResultContract<I, O> { internal abstract fun run(i: I, done: (O) -> Unit) }
private val open = HashSet<Any>()
private fun types(m: List<String>): List<UTType> = m.flatMap { t -> when { t == "*/*" -> listOf(UTTypeItem); t.startsWith("audio/") && t.endsWith("*") -> listOf(UTTypeAudio); t.startsWith("video/") && t.endsWith("*") -> listOf(UTTypeMovie); t.startsWith("image/") && t.endsWith("*") -> listOf(UTTypeImage); else -> listOfNotNull(UTType.typeWithMIMEType(t)) } }.ifEmpty { listOf(UTTypeItem) }
private fun keep(u: NSURL): Uri? { val f = File(android.content.AppDirs.cache, "picked/" + java.util.UUID.randomUUID() + "/" + u.lastPathComponent); f.parentFile!!.mkdirs(); val d = NSData.dataWithContentsOfURL(u) ?: return null; d.writeToFile(f.path, true); return Uri.fromFile(f) }
private fun documents(m: List<String>, many: Boolean, done: (List<Uri>) -> Unit) = dispatch_async(dispatch_get_main_queue()) {
    val t = Links.top() ?: return@dispatch_async done(emptyList()); val v = UIDocumentPickerViewController(forOpeningContentTypes = types(m), asCopy = true); v.allowsMultipleSelection = many
    val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { open.remove(this); done(didPickDocumentsAtURLs.map { Uri.fromFile(File((it as NSURL).path!!)) }) }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { open.remove(this); done(emptyList()) } }
    open.add(d); v.delegate = d; t.presentViewController(v, true, null)
}
private fun photo(done: (Uri?) -> Unit) = dispatch_async(dispatch_get_main_queue()) {
    val t = Links.top() ?: return@dispatch_async done(null); val c = PHPickerConfiguration(); c.selectionLimit = 1; c.filter = PHPickerFilter.imagesFilter; val v = PHPickerViewController(c)
    val d = object : NSObject(), PHPickerViewControllerDelegateProtocol { override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) { open.remove(this); picker.dismissViewControllerAnimated(true, null); val p = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return done(null)
        // As JPEG, turned the right way up: iPhone photos are HEIC and carry a turn of their own.
        p.loadDataRepresentationForTypeIdentifier(UTTypeImage.identifier) { data, _ -> val j = data?.let { UIImage.imageWithData(it) }?.let { upright(it) }?.let { UIImageJPEGRepresentation(it, 0.95) }; val f = File(android.content.AppDirs.cache, "picked/" + java.util.UUID.randomUUID() + ".jpg"); f.parentFile!!.mkdirs(); done(if (j != null && j.writeToFile(f.path, true)) Uri.fromFile(f) else null) } } }
    open.add(d); v.delegate = d; t.presentViewController(v, true, null)
}
private fun upright(i: UIImage): UIImage { if (i.imageOrientation == UIImageOrientation.UIImageOrientationUp) return i; val f = UIGraphicsImageRendererFormat.defaultFormat(); f.scale = i.scale; return UIGraphicsImageRenderer(i.size, f).imageWithActions { i.drawAtPoint(platform.CoreGraphics.CGPointMake(0.0, 0.0)) } }

class ActivityResultContracts private constructor() {
    class RequestPermission : ActivityResultContract<String, Boolean>() { override fun run(i: String, done: (Boolean) -> Unit) = arvio.compat.Permissions.ask(i, done) }
    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() { override fun run(i: Array<String>, done: (Map<String, Boolean>) -> Unit) { val o = HashMap<String, Boolean>(); fun next(n: Int) { if (n == i.size) done(o) else arvio.compat.Permissions.ask(i[n]) { o[i[n]] = it; next(n + 1) } }; next(0) } }
    class GetContent : ActivityResultContract<String, Uri?>() { override fun run(i: String, done: (Uri?) -> Unit) { if (i.startsWith("image/")) photo(done) else documents(listOf(i), false) { done(it.firstOrNull()) } } }
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() { override fun run(i: Array<String>, done: (Uri?) -> Unit) = documents(i.toList(), false) { done(it.firstOrNull()) } }
    class OpenMultipleDocuments : ActivityResultContract<Array<String>, List<Uri>>() { override fun run(i: Array<String>, done: (List<Uri>) -> Unit) = documents(i.toList(), true, done) }
}
