package com.viewer.drawings.parse;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Strips active-content vectors from an SVG before we persist it. Applied
 * to every SVG we store — both operator-uploaded {@code .svg} files and
 * the SVGs we generate from DXF imports — so that by the time the bytes
 * reach the viewer or the compare pane, there is nothing dangerous in
 * them regardless of how the client chooses to render.
 *
 * <h2>What gets removed</h2>
 * <ul>
 *   <li>{@code <script>}, {@code <foreignObject>}, {@code <handler>} and
 *       any animation hook that can carry a script ({@code <set>},
 *       {@code <animate*>} with {@code href} resolving off-document).</li>
 *   <li>Any attribute whose name starts with {@code on} (event handlers).</li>
 *   <li>{@code href} / {@code xlink:href} / {@code src} values that use the
 *       {@code javascript:} or {@code data:text/html} schemes, or that point
 *       to an external origin. Same-document fragment references
 *       ({@code #id}) are allowed.</li>
 *   <li>Any DOCTYPE and external entity declarations (already blocked by
 *       {@link SvgInspector} but belt-and-braces here too).</li>
 * </ul>
 *
 * <h2>What stays</h2>
 * Drawing content — paths, polylines, rectangles, circles, groups, style
 * attributes (inline CSS without {@code expression()}), per-layer
 * {@code data-layer} attributes used by the Angular viewer. The output is
 * still a valid SVG.
 */
public final class SvgSanitizer {

    private static final Set<String> DISALLOWED_ELEMENTS = Set.of(
        "script", "foreignobject", "handler",
        "feimage", "use-script",
        "set", "animate", "animatecolor", "animatemotion", "animatetransform");

    private static final Set<String> HREF_ATTRIBUTES = Set.of("href", "xlink:href", "src");

    private SvgSanitizer() {}

    public static byte[] sanitize(byte[] bytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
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
            clean(doc.getDocumentElement());
            return serialise(doc);
        } catch (Exception ex) {
            // The input is not well-formed XML. Rather than silently store a
            // possibly-dangerous byte stream, replace with an empty SVG
            // placeholder so the downstream render path is always safe.
            return emptyPlaceholder();
        }
    }

    private static void clean(Element element) {
        if (element == null) return;
        // Attribute pass — iterate a copy because we mutate during walk.
        NamedNodeMap attrs = element.getAttributes();
        List<String> toRemove = new ArrayList<>();
        for (int i = 0; i < attrs.getLength(); i++) {
            Node attr = attrs.item(i);
            String name = attr.getNodeName();
            String lowered = name.toLowerCase(Locale.ROOT);
            if (lowered.startsWith("on")) {
                toRemove.add(name);
                continue;
            }
            if (HREF_ATTRIBUTES.contains(lowered)) {
                if (!isSafeUrl(attr.getNodeValue())) toRemove.add(name);
            }
            if (lowered.equals("style") && containsCssExpression(attr.getNodeValue())) {
                toRemove.add(name);
            }
        }
        for (String name : toRemove) element.removeAttribute(name);

        // Child-node pass — walk into a snapshot, remove disallowed subtrees.
        NodeList children = element.getChildNodes();
        List<Node> removals = new ArrayList<>();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) continue;
            String localName = child.getLocalName() != null ? child.getLocalName() : child.getNodeName();
            if (DISALLOWED_ELEMENTS.contains(localName.toLowerCase(Locale.ROOT))) {
                removals.add(child);
            } else {
                clean((Element) child);
            }
        }
        for (Node n : removals) element.removeChild(n);
    }

    private static boolean isSafeUrl(String value) {
        if (value == null) return true;
        String trimmed = value.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) return true;
        if (trimmed.startsWith("#")) return true; // same-document fragment
        if (trimmed.startsWith("javascript:")) return false;
        if (trimmed.startsWith("data:") && !trimmed.startsWith("data:image/")) return false;
        // External references (http(s)://, //, file://, ftp://, etc.) are
        // stripped because they let the SVG pull script-bearing assets from
        // arbitrary origins at render time.
        if (trimmed.startsWith("http:") || trimmed.startsWith("https:")
            || trimmed.startsWith("//") || trimmed.contains("://")) {
            return false;
        }
        return true;
    }

    private static boolean containsCssExpression(String value) {
        if (value == null) return false;
        String lowered = value.toLowerCase(Locale.ROOT);
        return lowered.contains("expression(") || lowered.contains("javascript:");
    }

    private static byte[] serialise(Document doc) throws Exception {
        Transformer t = TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        StringWriter out = new StringWriter();
        t.transform(new DOMSource(doc), new StreamResult(out));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] emptyPlaceholder() {
        return ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 100\">"
            + "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>"
            + "<text x=\"50\" y=\"55\" text-anchor=\"middle\" font-family=\"sans-serif\" font-size=\"8\" fill=\"#888\">"
            + "[blocked: unsafe svg]"
            + "</text></svg>").getBytes(StandardCharsets.UTF_8);
    }
}
