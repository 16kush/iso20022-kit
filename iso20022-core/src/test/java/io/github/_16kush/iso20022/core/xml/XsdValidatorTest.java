package io.github._16kush.iso20022.core.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.iso20022.core.model.MessageType;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class XsdValidatorTest {
    private static final String SCHEMA_FILE = "synthetic-pacs.008.001.08.xsd";
    private static final String VALID_PACS_008 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <FIToFICstmrCdtTrf>
                <GrpHdr>
                  <MsgId>SYNTH-MSG-001</MsgId>
                  <CreDtTm>2026-12-29T10:15:30Z</CreDtTm>
                  <NbOfTxs>1</NbOfTxs>
                  <CtrlSum>100.00</CtrlSum>
                </GrpHdr>
                <CdtTrfTxInf>
                  <PmtId>
                    <EndToEndId>E2E-001</EndToEndId>
                  </PmtId>
                  <IntrBkSttlmAmt Ccy="EUR">100.00</IntrBkSttlmAmt>
                </CdtTrfTxInf>
              </FIToFICstmrCdtTrf>
            </Document>
            """;

    private static final String INVALID_PACS_008 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <FIToFICstmrCdtTrf>
                <GrpHdr>
                  <MsgId>THIS-MESSAGE-ID-IS-WAY-TOO-LONG-FOR-MAX-35-TEXT</MsgId>
                  <CreDtTm>2026-12-29T10:15:30Z</CreDtTm>
                  <NbOfTxs>0</NbOfTxs>
                </GrpHdr>
                <CdtTrfTxInf>
                  <PmtId>
                    <EndToEndId>E2E-001</EndToEndId>
                  </PmtId>
                  <IntrBkSttlmAmt>100.00</IntrBkSttlmAmt>
                </CdtTrfTxInf>
              </FIToFICstmrCdtTrf>
            </Document>
            """;

    private static final String XXE_PACS_008 = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE Document [
              <!ENTITY secret SYSTEM "file:///etc/passwd">
            ]>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <Data>&secret;</Data>
            </Document>
            """;

    @Test
    void validatesCleanSyntheticDocument(@TempDir Path tempDir) throws Exception {
        Path xsdDir = copySyntheticSchema(tempDir);
        XsdValidator validator = new XsdValidator(xsdDir);

        List<XsdValidator.XsdValidationError> errors = validator.validate(VALID_PACS_008, MessageType.PACS_008);
        assertThat(errors).isEmpty();
    }

    @Test
    void collectsMultipleSchemaViolations(@TempDir Path tempDir) throws Exception {
        Path xsdDir = copySyntheticSchema(tempDir);
        XsdValidator validator = new XsdValidator(xsdDir);

        List<XsdValidator.XsdValidationError> errors = validator.validate(INVALID_PACS_008, MessageType.PACS_008);
        assertThat(errors).hasSizeGreaterThanOrEqualTo(3);
        assertThat(errors).allSatisfy(error -> assertThat(error.ruleId()).isEqualTo("ISO-XSD-001"));
    }

    @Test
    void acceptsMatchingSha256PinsInBothManifestFormats(@TempDir Path tempDir) throws Exception {
        Path xsdDir = copySyntheticSchema(tempDir);
        String sha256 = sha256Hex(xsdDir.resolve(SCHEMA_FILE));

        Path sumManifest = tempDir.resolve("SHA256SUMS");
        Files.writeString(sumManifest, "# comment\n\n" + sha256.toUpperCase() + "  " + SCHEMA_FILE + "\n",
                StandardCharsets.UTF_8);
        Map<String, String> sumPins = XsdValidator.loadSha256Manifest(sumManifest);
        assertThat(sumPins).containsExactlyEntriesOf(Map.of(SCHEMA_FILE, sha256));
        assertThat(new XsdValidator(xsdDir, sumPins).validate(VALID_PACS_008, MessageType.PACS_008)).isEmpty();

        Path kvManifest = tempDir.resolve("pins.txt");
        Files.writeString(kvManifest, "# key=value format\n" + SCHEMA_FILE + "=" + sha256 + "\n",
                StandardCharsets.UTF_8);
        Map<String, String> kvPins = XsdValidator.loadSha256Manifest(kvManifest);
        assertThat(kvPins).containsExactlyEntriesOf(Map.of(SCHEMA_FILE, sha256));
        assertThat(new XsdValidator(xsdDir, kvPins).validate(VALID_PACS_008, MessageType.PACS_008)).isEmpty();
    }

    @Test
    void rejectsSha256PinMismatchAndMissingPin(@TempDir Path tempDir) throws Exception {
        Path xsdDir = copySyntheticSchema(tempDir);
        String wrongDigest = "0".repeat(64);
        XsdValidator mismatchValidator = new XsdValidator(xsdDir, Map.of(SCHEMA_FILE, wrongDigest));

        assertThatThrownBy(() -> mismatchValidator.validate(VALID_PACS_008, MessageType.PACS_008))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("SHA-256 mismatch");

        XsdValidator missingPinValidator = new XsdValidator(xsdDir, Map.of("other.xsd", wrongDigest));
        assertThatThrownBy(() -> missingPinValidator.validate(VALID_PACS_008, MessageType.PACS_008))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("Missing SHA-256 pin");
    }

    @Test
    void rejectsXxeBeforeSchemaValidationRuns(@TempDir Path tempDir) throws Exception {
        Path xsdDir = copySyntheticSchema(tempDir);
        XsdValidator validator = new XsdValidator(xsdDir);

        assertThatThrownBy(() -> validator.validate(XXE_PACS_008, MessageType.PACS_008))
                .isInstanceOf(IsoXmlException.class);
    }

    @Test
    void rejectsMissingSchemaAndInvalidManifest(@TempDir Path tempDir) throws Exception {
        Path emptyDir = Files.createDirectory(tempDir.resolve("empty"));
        XsdValidator validator = new XsdValidator(emptyDir);
        assertThatThrownBy(() -> validator.validate(VALID_PACS_008, MessageType.PACS_008))
                .isInstanceOf(IsoXmlException.class)
                .hasMessageContaining("No matching XSD");

        Path badManifest = tempDir.resolve("bad.manifest");
        Files.writeString(badManifest, "not-a-valid-line\n", StandardCharsets.UTF_8);
        assertThatThrownBy(() -> XsdValidator.loadSha256Manifest(badManifest))
                .isInstanceOf(IsoXmlException.class);
    }

    private static Path copySyntheticSchema(Path tempDir) throws Exception {
        Path xsdDir = Files.createDirectories(tempDir.resolve("schemas"));
        Path target = xsdDir.resolve(SCHEMA_FILE);
        try (InputStream in = XsdValidatorTest.class.getResourceAsStream("/schemas/" + SCHEMA_FILE)) {
            assertThat(in).as("synthetic test XSD resource").isNotNull();
            Files.copy(in, target);
        }
        return xsdDir;
    }

    private static String sha256Hex(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(Files.readAllBytes(file));
        return HexFormat.of().formatHex(digest.digest());
    }
}
