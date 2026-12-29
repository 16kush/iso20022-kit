package io.github._16kush.iso20022.core.xml;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Size-bounded XML parser configured to reject DOCTYPE declarations, external entities,
 * XInclude, and entity-expansion bombs before building a DOM.
 */
public final class HardenedXmlParser {
    public static final int DEFAULT_MAX_BYTES = 10 * 1024 * 1024;
    public static final int DEFAULT_ENTITY_EXPANSION_LIMIT = 1000;

    private static final String FEATURE_DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";
    private static final String FEATURE_EXTERNAL_GENERAL_ENTITIES =
            "http://xml.org/sax/features/external-general-entities";
    private static final String FEATURE_EXTERNAL_PARAMETER_ENTITIES =
            "http://xml.org/sax/features/external-parameter-entities";
    private static final String FEATURE_LOAD_EXTERNAL_DTD =
            "http://apache.org/xml/features/nonvalidating/load-external-dtd";
    private static final String ATTR_ENTITY_EXPANSION_LIMIT = "jdk.xml.entityExpansionLimit";
    private static final int READ_BUFFER_SIZE = 8192;

    private final int maxBytes;

    public HardenedXmlParser() {
        this(DEFAULT_MAX_BYTES);
    }

    public HardenedXmlParser(int maxBytes) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive: " + maxBytes);
        }
        this.maxBytes = maxBytes;
    }

    public Document parseDocument(InputStream in) {
        Objects.requireNonNull(in, "in must not be null");
        byte[] bytes = readBounded(in);
        return parseBytes(bytes);
    }

    public Document parseDocument(Path path) {
        Objects.requireNonNull(path, "path must not be null");
        try {
            if (Files.isRegularFile(path) && Files.size(path) > maxBytes) {
                throw new IsoXmlException("XML payload exceeds maximum allowed size of " + maxBytes + " bytes");
            }
            try (InputStream in = Files.newInputStream(path)) {
                return parseDocument(in);
            }
        } catch (IOException e) {
            throw new IsoXmlException("Failed to read XML file: " + path, e);
        }
    }

    public Document parseDocument(String xml) {
        Objects.requireNonNull(xml, "xml must not be null");
        // Every UTF-16 code unit encodes to at least one UTF-8 byte, so this avoids allocating huge buffers.
        if (xml.length() > maxBytes) {
            throw new IsoXmlException("XML payload exceeds maximum allowed size of " + maxBytes + " bytes");
        }
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > maxBytes) {
            throw new IsoXmlException("XML payload exceeds maximum allowed size of " + maxBytes + " bytes");
        }
        return parseBytes(bytes);
    }

    public CanonicalDocument parse(InputStream in) {
        return CanonicalExtractor.extract(parseDocument(in));
    }

    public CanonicalDocument parse(Path path) {
        return CanonicalExtractor.extract(parseDocument(path));
    }

    public CanonicalDocument parse(String xml) {
        return CanonicalExtractor.extract(parseDocument(xml));
    }

    public static DocumentBuilderFactory newSecureDocumentBuilderFactory() {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature(FEATURE_DISALLOW_DOCTYPE, true);
            factory.setFeature(FEATURE_EXTERNAL_GENERAL_ENTITIES, false);
            factory.setFeature(FEATURE_EXTERNAL_PARAMETER_ENTITIES, false);
            factory.setFeature(FEATURE_LOAD_EXTERNAL_DTD, false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (ParserConfigurationException | IllegalArgumentException e) {
            throw new IsoXmlException("Failed to apply mandatory XML security configuration", e);
        }
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setNamespaceAware(true);
        factory.setValidating(false);
        setOptionalAttribute(factory, ATTR_ENTITY_EXPANSION_LIMIT, String.valueOf(DEFAULT_ENTITY_EXPANSION_LIMIT));
        return factory;
    }

    public static XMLInputFactory newSecureXmlInputFactory() {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        try {
            factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
            factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        } catch (IllegalArgumentException e) {
            throw new IsoXmlException("Failed to apply mandatory StAX security configuration", e);
        }
        setOptionalProperty(factory, XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        setOptionalProperty(factory, ATTR_ENTITY_EXPANSION_LIMIT, String.valueOf(DEFAULT_ENTITY_EXPANSION_LIMIT));
        factory.setXMLResolver((publicId, systemId, baseUri, namespace) -> {
            throw new XMLStreamException("External entities are forbidden: " + systemId);
        });
        return factory;
    }

    private Document parseBytes(byte[] bytes) {
        try {
            DocumentBuilder builder = newSecureDocumentBuilderFactory().newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> {
                throw new SAXException("External entities are forbidden: " + systemId);
            });
            builder.setErrorHandler(StrictErrorHandler.INSTANCE);
            return builder.parse(new InputSource(new ByteArrayInputStream(bytes)));
        } catch (SAXParseException e) {
            throw new IsoXmlException(
                    "Malformed or forbidden XML at line " + e.getLineNumber()
                            + ", column " + e.getColumnNumber() + ": " + e.getMessage(),
                    e);
        } catch (SAXException | ParserConfigurationException e) {
            throw new IsoXmlException("XML rejected by hardened parser: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new IsoXmlException("Failed to read XML stream: " + e.getMessage(), e);
        }
    }

    private byte[] readBounded(InputStream in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, READ_BUFFER_SIZE));
        byte[] buffer = new byte[READ_BUFFER_SIZE];
        int total = 0;
        try {
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IsoXmlException("XML payload exceeds maximum allowed size of " + maxBytes + " bytes");
                }
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            throw new IsoXmlException("Failed to read XML stream: " + e.getMessage(), e);
        }
        return out.toByteArray();
    }

    private static void setOptionalAttribute(DocumentBuilderFactory factory, String name, Object value) {
        try {
            factory.setAttribute(name, value);
        } catch (IllegalArgumentException ignored) {
            // Optional implementation-specific limit; mandatory DOCTYPE/entity protections remain active.
        }
    }

    private static void setOptionalProperty(XMLInputFactory factory, String name, Object value) {
        try {
            factory.setProperty(name, value);
        } catch (IllegalArgumentException ignored) {
            // Not every StAX implementation recognizes ACCESS_EXTERNAL_SCHEMA or JDK expansion limits.
        }
    }

    private enum StrictErrorHandler implements ErrorHandler {
        INSTANCE;

        @Override
        public void warning(SAXParseException exception) {
            // Non-fatal warnings do not invalidate well-formedness.
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    }
}
