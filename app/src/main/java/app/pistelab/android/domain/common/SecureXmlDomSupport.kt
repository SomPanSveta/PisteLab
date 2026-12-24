package app.pistelab.android.domain.common

import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Pure-Kotlin XXE-hardened DOM XML helper compatible with both Desktop JVM Xerces and Android
 * Harmony `DocumentBuilderFactoryImpl` (which throws [UnsupportedOperationException] on unguarded
 * `setXIncludeAware` / `FEATURE_SECURE_PROCESSING` calls).
 */
object SecureXmlDomSupport {

    private val COLLAPSE_WHITESPACE_REGEX = Regex("""\s+""")

    fun parseXmlDocument(
        rawXml: String,
        namespaceAware: Boolean = true
    ): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = namespaceAware
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        return factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(rawXml.toByteArray(Charsets.UTF_8)))
    }

    fun elementsByLocalName(parent: Element, localName: String): List<Element> {
        val list = ArrayList<Element>()
        fun walk(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val el = child as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) {
                        list.add(el)
                    }
                    walk(el)
                }
            }
        }
        walk(parent)
        return list
    }

    fun firstDescendantElement(parent: Element, localName: String): Element? {
        fun find(node: Node): Element? {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val el = child as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) return el
                    find(el)?.let { return it }
                }
            }
            return null
        }
        return find(parent)
    }

    fun firstDescendantText(parent: Element, localName: String): String? =
        firstDescendantElement(parent, localName)?.textContent

    fun firstChildElement(parent: Element, tagName: String, ignoreCase: Boolean = true): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE &&
                node.nodeName.equals(tagName, ignoreCase = ignoreCase)
            ) {
                return node as Element
            }
        }
        return null
    }

    fun childText(parent: Element, tagName: String, ignoreCase: Boolean = true): String? =
        firstChildElement(parent, tagName, ignoreCase)?.textContent

    fun parseFlexibleIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    fun cleanCollapsedWhitespace(raw: String?): String? =
        raw?.trim()?.replace(COLLAPSE_WHITESPACE_REGEX, " ")?.takeIf { it.isNotEmpty() }
}
