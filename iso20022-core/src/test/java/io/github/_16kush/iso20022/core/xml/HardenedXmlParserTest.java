package io.github._16kush.iso20022.core.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.MessageType;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HardenedXmlParserTest {
    private static final String XXE_FILE_READ = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE Document [
              <!ENTITY secret SYSTEM "file:///etc/passwd">
            ]>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <Data>&secret;</Data>
            </Document>
            """;

    private static final String EXTERNAL_PARAMETER_ENTITY = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE Document [
              <!ENTITY % remote SYSTEM "file:///etc/passwd">
              %remote;
            ]>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>
            """;

    private static final String BILLION_LAUGHS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE Document [
              <!ENTITY lol "lol">
              <!ENTITY lol1 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
              <!ENTITY lol2 "&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;">
              <!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">
              <!ENTITY lol4 "&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;">
              <!ENTITY lol5 "&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;">
              <!ENTITY lol6 "&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;">
              <!ENTITY lol7 "&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;">
              <!ENTITY lol8 "&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;">
              <!ENTITY lol9 "&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;">
            ]>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <Data>&lol9;</Data>
            </Document>
            """;

    private final HardenedXmlParser parser = new HardenedXmlParser();

    @Test
    void rejectsXxeExternalFileRead() {
        assertThatThrownBy(() -> parser.parse(XXE_FILE_READ))
                .isInstanceOf(IsoXmlException.class);
    }

    @Test
    void rejectsExternalParameterEntityAndDtd() {
        assertThatThrownBy(() -> parser.parse(EXTERNAL_PARAMETER_ENTITY))
                .isInstanceOf(IsoXmlException.class);
    }

    @Test
    void rejectsBillionLaughsEntityExpansion() {
        assertThatThrownBy(() -> parser.parse(BILLION_LAUGHS))
                .isInstanceOf(IsoXmlException.class);
    }

    @Test
    void staxFactoryRejectsXxeAndBillionLaughs() {
        XMLInputFactory factory = HardenedXmlParser.newSecureXmlInputFactory();
        assertThat(factory.getProperty(XMLInputFactory.SUPPORT_DTD)).isEqualTo(Boolean.FALSE);
        assertThat(factory.getProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES)).isEqualTo(Boolean.FALSE);

        assertThatThrownBy(() -> drainStax(factory, XXE_FILE_READ))
                .isInstanceOf(XMLStreamException.class);
        assertThatThrownBy(() -> drainStax(factory, BILLION_LAUGHS))
                .isInstanceOf(XMLStreamException.class);
    }

    @Test
    void documentBuilderFactoryEnforcesHardeningFeatures() throws Exception {
        DocumentBuilderFactory factory = HardenedXmlParser.newSecureDocumentBuilderFactory();
        assertThat(factory.getFeature(XMLConstants.FEATURE_SECURE_PROCESSING)).isTrue();
        assertThat(factory.getFeature("http://apache.org/xml/features/disallow-doctype-decl")).isTrue();
        assertThat(factory.getFeature("http://xml.org/sax/features/external-general-entities")).isFalse();
        assertThat(factory.getFeature("http://xml.org/sax/features/external-parameter-entities")).isFalse();
        assertThat(factory.getFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd")).isFalse();
        assertThat(factory.isXIncludeAware()).isFalse();
        assertThat(factory.isExpandEntityReferences()).isFalse();
        assertThat(factory.isNamespaceAware()).isTrue();
        assertThat(factory.getAttribute(XMLConstants.ACCESS_EXTERNAL_DTD)).isEqualTo("");
        assertThat(factory.getAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA)).isEqualTo("");
    }

    @Test
    void rejectsOversizePayloadsAcrossInputs(@TempDir Path tempDir) throws Exception {
        HardenedXmlParser tinyParser = new HardenedXmlParser(64);
        String oversize = "<Document>" + "A".repeat(80) + "</Document>";
        Path oversizeFile = tempDir.resolve("oversize.xml");
        Files.writeString(oversizeFile, oversize, StandardCharsets.UTF_8);

        assertThatThrownBy(() -> tinyParser.parse(oversize))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("64 bytes");
        assertThatThrownBy(() -> tinyParser.parse(new ByteArrayInputStream(oversize.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("64 bytes");
        assertThatThrownBy(() -> tinyParser.parse(oversizeFile))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("64 bytes");
    }

    @Test
    void rejectsMalformedXmlAndInvalidMaxBytes() {
        assertThatThrownBy(() -> new HardenedXmlParser(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("<Document><Broken></Document>"))
                .isInstanceOf(IsoXmlException.class);
    }

    @Test
    void allowsUnknownRootAndNamespaceSoRulesCanReportIt() {
        CanonicalDocument doc = parser.parse("<CustomRoot xmlns=\"urn:example:unknown\"><Id>1</Id></CustomRoot>");
        assertThat(doc.messageType()).isEmpty();
        assertThat(doc.namespaceUri()).isEqualTo("urn:example:unknown");
        assertThat(doc.valuesAt("/CustomRoot/Id")).containsExactly("1");
    }

    @Test
    void resolvesSupportedMessageTypesFromNamespace() {
        assertThat(MessageType.fromNamespace("urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"))
                .contains(MessageType.PACS_008);
        assertThat(MessageType.fromNamespace("urn:iso:std:iso:20022:tech:xsd:pacs.009.001.10"))
                .contains(MessageType.PACS_009);
        assertThat(MessageType.fromNamespace("urn:iso:std:iso:20022:tech:xsd:pain.001.001.09"))
                .contains(MessageType.PAIN_001);
        assertThat(MessageType.fromNamespace("urn:iso:std:iso:20022:tech:xsd:camt.053.001.08"))
                .isEmpty();
    }

    private static void drainStax(XMLInputFactory factory, String xml) throws XMLStreamException {
        XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(xml));
        try {
            while (reader.hasNext()) {
                reader.next();
            }
        } finally {
            reader.close();
        }
    }
}
