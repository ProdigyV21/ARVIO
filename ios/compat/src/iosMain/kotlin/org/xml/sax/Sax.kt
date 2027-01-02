package org.xml.sax
open class SAXException(m: String?, c: Throwable? = null) : Exception(m, c)
open class SAXParseException(m: String?, val lineNumber: Int = -1) : SAXException(m)
interface Attributes { val length: Int; fun getValue(n: String): String?; fun getValue(i: Int): String?; fun getQName(i: Int): String?; fun getLocalName(i: Int): String? }
class InputSource(val byteStream: java.io.InputStream?) { var encoding: String? = null }
fun interface EntityResolver { fun resolveEntity(publicId: String?, systemId: String?): InputSource? }
