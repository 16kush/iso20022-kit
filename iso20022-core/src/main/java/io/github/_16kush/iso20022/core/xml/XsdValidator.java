package io.github._16kush.iso20022.core.xml;

import io.github._16kush.iso20022.core.model.MessageType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Validates ISO 20022 XML against user-supplied XSDs with optional SHA-256 pinning.
 * Input XML and schema files are both parsed via {@link HardenedXmlParser} first.
 */
public final class XsdValidator {
    public static final String RULE_ID = "ISO-XSD-001";

    private static final Pattern SHA256SUM_LINE = Pattern.compile("^([0-9a-fA-F]{64})\\s+\\*?(.+)$");
    private static final Pattern HEX_SHA256 = Pattern.compile("^[0-9a-fA-F]{64}$");

    private final Path xsdDir;
    private final Map<String, String> sha256Pins;
    private final HardenedXmlParser parser;

    public record XsdValidationError(String ruleId, String message, int line, int column) {
    }

    public XsdValidator(Path xsdDir) {
        this(xsdDir, Collections.emptyMap());
    }

    public XsdValidator(Path xsdDir, Map<String, String> sha256Pins) {
        this.xsdDir = Objects.requireNonNull(xsdDir, "xsdDir must not be null");
        this.sha256Pins = normalizePins(sha256Pins);
        this.parser = new HardenedXmlParser();
    }

    /**
     * Loads SHA-256 pins from either {@code sha256sum} format ({@code <sha256>  <filename>})
     * or {@code <filename>=<sha256>}. Blank lines and {@code #} comments are ignored.
     */
    public static Map<String, String> loadSha256Manifest(Path manifestFile) {
        Objects.requireNonNull(manifestFile, "manifestFile must not be null");
        List<String> lines;
        try {
            lines = Files.readAllLines(manifestFile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IsoXmlException("Failed to read SHA-256 manifest: " + manifestFile, e);
        }

        Map<String, String> pins = new LinkedHashMap<>();
        int lineNo = 0;
        for (String rawLine : lines) {
            lineNo++;
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String filename;
            String digest;
            Matcher sumMatcher = SHA256SUM_LINE.matcher(line);
            if (sumMatcher.matches()) {
                digest = sumMatcher.group(1).toLowerCase(Locale.ROOT);
                filename = sumMatcher.group(2).trim();
            } else {
                int eq = line.lastIndexOf('=');
                if (eq <= 0 || eq == line.length() - 1) {
                    throw new IsoXmlException("Invalid SHA-256 manifest entry at line " + lineNo + ": " + line);
                }
                filename = line.substring(0, eq).trim();
                digest = line.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
                if (filename.isEmpty() || !HEX_SHA256.matcher(digest).matches()) {
                    throw new IsoXmlException("Invalid SHA-256 manifest entry at line " + lineNo + ": " + line);
                }
            }
            if (pins.containsKey(filename)) {
                throw new IsoXmlException("Duplicate SHA-256 manifest entry for file: " + filename);
            }
            pins.put(filename, digest);
        }
        return Collections.unmodifiableMap(pins);
    }

    public static SchemaFactory newSecureSchemaFactory() {
        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (SAXException | IllegalArgumentException e) {
            throw new IsoXmlException("Failed to apply mandatory XSD security configuration", e);
        }
        return factory;
    }

    public List<XsdValidationError> validate(Path xmlPath, MessageType messageType) {
        Document xmlDoc = parser.parseDocument(xmlPath);
        return validateDocument(xmlDoc, messageType);
    }

    public List<XsdValidationError> validate(String xml, MessageType messageType) {
        Document xmlDoc = parser.parseDocument(xml);
        return validateDocument(xmlDoc, messageType);
    }

    private List<XsdValidationError> validateDocument(Document xmlDoc, MessageType messageType) {
        Element root = xmlDoc.getDocumentElement();
        if (root == null) {
            throw new IsoXmlException("XML document has no root element");
        }
        String rootNamespace = root.getNamespaceURI() == null ? "" : root.getNamespaceURI();

        MatchedSchema matched = findMatchingSchema(rootNamespace, messageType);
        verifySha256Pin(matched.file());

        Schema schema;
        try {
            schema = newSecureSchemaFactory().newSchema(new DOMSource(matched.document()));
        } catch (SAXException e) {
            throw new IsoXmlException("Failed to compile XSD schema " + matched.file() + ": " + e.getMessage(), e);
        }

        List<XsdValidationError> errors = new ArrayList<>();
        Validator validator = schema.newValidator();
        validator.setErrorHandler(new CollectingErrorHandler(errors));
        try {
            validator.validate(new DOMSource(xmlDoc));
        } catch (SAXException e) {
            if (errors.isEmpty()) {
                throw new IsoXmlException("XSD validation failed: " + e.getMessage(), e);
            }
        } catch (IOException e) {
            throw new IsoXmlException("I/O error during XSD validation: " + e.getMessage(), e);
        }
        return List.copyOf(errors);
    }

    private MatchedSchema findMatchingSchema(String rootNamespace, MessageType messageType) {
        if (!Files.isDirectory(xsdDir)) {
            throw new IsoXmlException("XSD directory does not exist: " + xsdDir);
        }
        List<Path> xsdFiles;
        try (Stream<Path> stream = Files.list(xsdDir)) {
            xsdFiles = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xsd"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new IsoXmlException("Failed to list XSD directory: " + xsdDir, e);
        }

        MatchedSchema prefixFallback = null;
        for (Path xsdFile : xsdFiles) {
            Document xsdDoc = parser.parseDocument(xsdFile);
            Element root = xsdDoc.getDocumentElement();
            if (root == null) {
                continue;
            }
            String targetNamespace = root.getAttribute("targetNamespace").trim();
            if (!rootNamespace.isEmpty() && targetNamespace.equals(rootNamespace)) {
                return new MatchedSchema(xsdFile, xsdDoc);
            }
            if (prefixFallback == null
                    && messageType != null
                    && targetNamespace.startsWith(messageType.namespacePrefix())) {
                prefixFallback = new MatchedSchema(xsdFile, xsdDoc);
            }
        }
        if (prefixFallback != null) {
            return prefixFallback;
        }
        throw new IsoXmlException("No matching XSD found in " + xsdDir + " for namespace '" + rootNamespace + "'");
    }

    private void verifySha256Pin(Path xsdFile) {
        if (sha256Pins.isEmpty()) {
            return;
        }
        String fileName = xsdFile.getFileName().toString();
        String expected = sha256Pins.get(fileName);
        if (expected == null) {
            throw new IsoXmlException("Missing SHA-256 pin for XSD file: " + fileName);
        }
        String actual = sha256Hex(xsdFile);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII))) {
            throw new IsoXmlException(
                    "SHA-256 mismatch for XSD file " + fileName + ": expected " + expected + ", got " + actual);
        }
    }

    private static String sha256Hex(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException | IOException e) {
            throw new IsoXmlException("Failed to compute SHA-256 for XSD file: " + file, e);
        }
    }

    private static Map<String, String> normalizePins(Map<String, String> rawPins) {
        if (rawPins == null || rawPins.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rawPins.entrySet()) {
            String filename = Objects.requireNonNull(entry.getKey(), "pin filename must not be null").trim();
            String digest = Objects.requireNonNull(entry.getValue(), "pin digest must not be null")
                    .trim()
                    .toLowerCase(Locale.ROOT);
            if (filename.isEmpty()) {
                throw new IllegalArgumentException("pin filename must not be blank");
            }
            if (!HEX_SHA256.matcher(digest).matches()) {
                throw new IllegalArgumentException("invalid SHA-256 hex digest for " + filename);
            }
            normalized.put(filename, digest);
        }
        return Collections.unmodifiableMap(normalized);
    }

    private record MatchedSchema(Path file, Document document) {
    }

    private static final class CollectingErrorHandler implements ErrorHandler {
        private final List<XsdValidationError> errors;

        CollectingErrorHandler(List<XsdValidationError> errors) {
            this.errors = errors;
        }

        @Override
        public void warning(SAXParseException exception) {
            // Warnings are non-blocking.
        }

        @Override
        public void error(SAXParseException exception) {
            errors.add(toError(exception));
        }

        @Override
        public void fatalError(SAXParseException exception) {
            errors.add(toError(exception));
        }

        private static XsdValidationError toError(SAXParseException exception) {
            String msg = exception.getMessage() == null ? "Schema validation error" : exception.getMessage();
            return new XsdValidationError(RULE_ID, msg, exception.getLineNumber(), exception.getColumnNumber());
        }
    }
}
