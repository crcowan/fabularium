package com.luxlunae.fabularium.play

import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * Pure JVM XML parser configuration hardened against XXE, external DTDs, and entity expansion.
 * Kept free of JNI class-initializer side effects so JVM unit tests and non-Babel parsers
 * can use it without loading `libbabel.so`.
 */
object SecureXmlParserFactory {

    @JvmStatic
    fun newSecureDocumentBuilderFactory(): DocumentBuilderFactory {
        val dbf = DocumentBuilderFactory.newInstance()
        dbf.isCoalescing = true
        dbf.isExpandEntityReferences = false
        trySetFeature(dbf, XMLConstants.FEATURE_SECURE_PROCESSING, true)
        trySetFeature(dbf, "http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetFeature(dbf, "http://xml.org/sax/features/external-general-entities", false)
        trySetFeature(dbf, "http://xml.org/sax/features/external-parameter-entities", false)
        trySetFeature(dbf, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        try {
            dbf.isXIncludeAware = false
        } catch (_: UnsupportedOperationException) {
            // Not supported by older Android Harmony Expat DOM parser.
        } catch (_: AbstractMethodError) {
            // Ignore parser implementations lacking XInclude toggle.
        }
        return dbf
    }

    @JvmStatic
    @Throws(ParserConfigurationException::class)
    fun newSecureDocumentBuilder(): DocumentBuilder {
        return newSecureDocumentBuilderFactory().newDocumentBuilder().apply {
            setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
    }

    private fun trySetFeature(dbf: DocumentBuilderFactory, name: String, value: Boolean) {
        try {
            dbf.setFeature(name, value)
        } catch (_: ParserConfigurationException) {
            // Ignore parser-specific feature flags that an implementation does not recognize.
        } catch (_: AbstractMethodError) {
            // Ignore legacy parser implementations.
        }
    }
}
