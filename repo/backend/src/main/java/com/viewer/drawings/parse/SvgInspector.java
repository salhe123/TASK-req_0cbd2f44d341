package com.viewer.drawings.parse;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * XML-parses an SVG and verifies the root element is &lt;svg&gt;. Also
 * extracts the first &lt;title&gt; element's text content, used as a
 * fallback sheet number for SVG imports.
 */
public final class SvgInspector {

    public record SvgMetadata(boolean valid, String title) {}

    private SvgInspector() {}

    public static SvgMetadata inspect(byte[] bytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // Secure defaults: disable external entity resolution.
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setNamespaceAware(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            Document doc = builder.parse(new InputSource(new ByteArrayInputStream(bytes)));
            String rootLocal = doc.getDocumentElement().getLocalName();
            String rootTag = rootLocal != null ? rootLocal : doc.getDocumentElement().getTagName();
            if (rootTag == null || !"svg".equalsIgnoreCase(stripNs(rootTag))) {
                return new SvgMetadata(false, null);
            }
            return new SvgMetadata(true, findTitle(doc).orElse(null));
        } catch (Exception ex) {
            return new SvgMetadata(false, null);
        }
    }

    public static SvgMetadata inspect(String content) {
        return inspect(content.getBytes(StandardCharsets.UTF_8));
    }

    private static String stripNs(String tag) {
        int colon = tag.indexOf(':');
        return colon < 0 ? tag : tag.substring(colon + 1);
    }

    private static Optional<String> findTitle(Document doc) {
        NodeList titles = doc.getElementsByTagNameNS("*", "title");
        if (titles == null) return Optional.empty();
        for (int i = 0; i < titles.getLength(); i++) {
            Node n = titles.item(i);
            String text = n.getTextContent();
            if (text != null && !text.isBlank()) {
                return Optional.of(text.trim());
            }
        }
        return Optional.empty();
    }
}
