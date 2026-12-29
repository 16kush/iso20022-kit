package io.github._16kush.iso20022.core.xml;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import javax.xml.XMLConstants;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * Extracts a DOM document into a flat, ordered list of canonical leaf entries.
 * Namespace prefixes are stripped and numeric text is never parsed so decimal scale stays intact.
 */
public final class CanonicalExtractor {
    private static final Set<String> ALWAYS_INDEXED_ELEMENTS = Set.of(
            "PmtInf",
            "CdtTrfTxInf",
            "DrctDbtTxInf",
            "Ustrd",
            "AdrLine");

    private CanonicalExtractor() {
    }

    public static CanonicalDocument extract(Document document) {
        Objects.requireNonNull(document, "document must not be null");
        Element root = document.getDocumentElement();
        if (root == null) {
            throw new IsoXmlException("XML document has no root element");
        }
        String namespaceUri = root.getNamespaceURI() == null ? "" : root.getNamespaceURI();
        MessageType messageType = MessageType.fromNamespace(namespaceUri).orElse(null);

        List<CanonicalEntry> entries = new ArrayList<>();
        String rootSegment = formatSegment(localName(root), 1, 1);
        walk(root, "/" + rootSegment, entries);
        return new CanonicalDocument(messageType, namespaceUri, entries);
    }

    private static void walk(Element element, String currentPath, List<CanonicalEntry> entries) {
        List<Element> childElements = collectChildElements(element);
        if (childElements.isEmpty()) {
            String value = extractTrimmedText(element);
            Map<String, String> attributes = extractAttributes(element);
            entries.add(new CanonicalEntry(currentPath, value, attributes));
            return;
        }

        Map<String, Integer> siblingCounts = new HashMap<>();
        for (Element child : childElements) {
            siblingCounts.merge(localName(child), 1, Integer::sum);
        }

        Map<String, Integer> seen = new HashMap<>();
        for (Element child : childElements) {
            String name = localName(child);
            int index = seen.merge(name, 1, Integer::sum);
            int total = siblingCounts.get(name);
            walk(child, currentPath + "/" + formatSegment(name, index, total), entries);
        }
    }

    private static List<Element> collectChildElements(Element parent) {
        List<Element> children = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                children.add((Element) node);
            }
        }
        return children;
    }

    private static String extractTrimmedText(Element element) {
        StringBuilder text = new StringBuilder();
        for (Node node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            short type = node.getNodeType();
            if (type == Node.TEXT_NODE || type == Node.CDATA_SECTION_NODE) {
                String data = node.getNodeValue();
                if (data != null) {
                    text.append(data);
                }
            }
        }
        return trimXmlWhitespace(text.toString());
    }

    private static Map<String, String> extractAttributes(Element element) {
        NamedNodeMap nodeMap = element.getAttributes();
        if (nodeMap == null || nodeMap.getLength() == 0) {
            return Map.of();
        }
        Map<String, String> attributes = new TreeMap<>();
        for (int i = 0; i < nodeMap.getLength(); i++) {
            Attr attr = (Attr) nodeMap.item(i);
            if (isNamespaceDeclaration(attr)) {
                continue;
            }
            attributes.put(localName(attr), attr.getValue() == null ? "" : attr.getValue());
        }
        return attributes;
    }

    private static boolean isNamespaceDeclaration(Attr attr) {
        String nodeName = attr.getNodeName();
        return XMLConstants.XMLNS_ATTRIBUTE.equals(nodeName)
                || XMLConstants.XMLNS_ATTRIBUTE.equals(attr.getPrefix())
                || XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attr.getNamespaceURI());
    }

    private static String formatSegment(String name, int index, int siblingCount) {
        if (ALWAYS_INDEXED_ELEMENTS.contains(name) || siblingCount > 1) {
            return name + "[" + index + "]";
        }
        return name;
    }

    private static String localName(Node node) {
        String local = node.getLocalName();
        return local != null ? local : node.getNodeName();
    }

    private static String trimXmlWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isXmlWhitespace(value.charAt(start))) {
            start++;
        }
        while (end > start && isXmlWhitespace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isXmlWhitespace(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n';
    }
}
