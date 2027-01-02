package org.junit.rules

import java.io.File

class TemporaryFolder {
    val root: File by lazy { File.createTempFile("junit", "").also { it.delete(); it.mkdirs() } }
    fun newFile(n: String): File = File(root, n).also { it.createNewFile() }
    fun newFile(): File = File.createTempFile("junit", null, root)
    fun newFolder(n: String): File = File(root, n).also { it.mkdirs() }
    fun newFolder(): File = newFolder("f" + kotlin.random.Random.nextInt(1_000_000))
}
class Timeout { companion object { fun seconds(n: Long) = Timeout(); fun millis(n: Long) = Timeout() } }
