@file:Suppress("unused")
package org.w3c.dom
interface NodeList { val length: Int; fun item(i: Int): Node? }
internal class Nodes(private val l: List<Node>) : NodeList { override val length get() = l.size; override fun item(i: Int) = l.getOrNull(i) }
open class Node internal constructor(val nodeName: String, val nodeType: Short) { var parentNode: Node? = null; internal set; internal val kids = ArrayList<Node>(); open val nodeValue: String? get() = null
    val childNodes: NodeList get() = Nodes(kids); val firstChild: Node? get() = kids.firstOrNull(); val nextSibling: Node? get() = parentNode?.kids?.let { it.getOrNull(it.indexOf(this) + 1) }; open val textContent: String get() = if (kids.size == 1) kids[0].textContent else buildString { kids.forEach { append(it.textContent) } }; fun hasChildNodes() = kids.isNotEmpty(); val localName get() = nodeName.substringAfter(':')
    fun getElementsByTagName(n: String): NodeList { val o = ArrayList<Node>(); fun go(x: Node) { for (k in x.kids) { if (k is Element) { if (n == "*" || k.tagName == n) o.add(k); go(k) } } }; go(this); return Nodes(o) }
    companion object { const val ELEMENT_NODE: Short = 1; const val TEXT_NODE: Short = 3; const val DOCUMENT_NODE: Short = 9 } }
class Text internal constructor(private val s: String) : Node("#text", 3) { override val nodeValue get() = s; override val textContent get() = s }
class Element internal constructor(val tagName: String) : Node(tagName, 1) { internal val a = LinkedHashMap<String, String>(); fun getAttribute(n: String): String = a[n] ?: ""; fun hasAttribute(n: String) = n in a }
class Document internal constructor() : Node("#document", 9) { val documentElement: Element get() = kids.firstOrNull { it is Element } as Element }
