@file:Suppress("unused", "UNUSED_PARAMETER")
package javax.xml.parsers
import java.io.InputStream
import org.w3c.dom.*
import org.xml.sax.*
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlReader
class ParserConfigurationException(m: String?) : Exception(m)
class DocumentBuilderFactory private constructor() { var isNamespaceAware = false; var isExpandEntityReferences = true; var isValidating = false; var isIgnoringComments = false; var isCoalescing = false; var isXIncludeAware = false; fun setFeature(n: String, v: Boolean) {}; fun newDocumentBuilder() = DocumentBuilder(); companion object { fun newInstance() = DocumentBuilderFactory() } }
class DocumentBuilder internal constructor() { fun setEntityResolver(r: EntityResolver?) {}; fun setErrorHandler(h: Any?) {}; fun parse(s: InputSource) = parse(s.byteStream!!)
    fun parse(i: InputStream): Document { val x = XmlReader(); val d = Document(); var at: Node = d; try { x.setInput(i, null); while (true) when (x.next()) { 1 -> break; 2 -> { val e = Element(x.name); for (k in 0 until x.attributeCount) e.a[x.getAttributeName(k)] = x.getAttributeValue(k); e.parentNode = at; at.kids.add(e); at = e }; 3 -> at = at.parentNode!!; 4 -> Text(x.text!!).let { it.parentNode = at; at.kids.add(it) } } } catch (e: XmlPullParserException) { throw SAXParseException(e.message, x.lineNumber) }; if (d.kids.none { it is Element }) throw SAXParseException("Unexpected end of document"); return d } }
class SAXParserFactory private constructor() { var isNamespaceAware = false; var isValidating = false; fun setFeature(n: String, v: Boolean) {}; fun newSAXParser() = SAXParser(); companion object { fun newInstance() = SAXParserFactory() } }
class SAXParser internal constructor() { fun parse(i: InputStream, h: org.xml.sax.helpers.DefaultHandler) { val x = XmlReader(); val a = object : Attributes { override val length get() = x.attributeCount; override fun getValue(n: String) = x.getAttributeValue(null, n); override fun getValue(i: Int): String? = x.getAttributeValue(i); override fun getQName(i: Int): String? = x.getAttributeName(i); override fun getLocalName(i: Int): String? = getQName(i) }
    try { x.setInput(i, null); h.startDocument(); while (true) when (x.next()) { 1 -> break; 2 -> h.startElement("", "", x.name, a); 3 -> h.endElement("", "", x.name); 4 -> { val c = x.text!!.toCharArray(); h.characters(c, 0, c.size) } }; h.endDocument() } catch (e: XmlPullParserException) { throw SAXParseException(e.message, x.lineNumber) } } }
