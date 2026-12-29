package io.github._16kush.iso20022.assertj;

import static io.github._16kush.iso20022.assertj.Iso20022Assertions.assertThatIso;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github._16kush.iso20022.core.diff.DiffMode;
import io.github._16kush.iso20022.core.diff.VolatilePathConfig;
import io.github._16kush.iso20022.core.model.MessageType;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Iso20022AssertionsTest {

    private static final String VALID_DEBTOR_IBAN = "DE89370400440532013000";
    private static final String VALID_CREDITOR_IBAN = "GB29NWBK60161331926819";
    private static final String INVALID_DEBTOR_IBAN = "DE89370400440532013001";

    private static String pacs008(
            String msgId,
            String creDtTm,
            String amount,
            String ctrlSum,
            String endToEndId,
            String uetr,
            String dbtrName,
            String dbtrIban,
            String cdtrOtherId) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <FIToFICstmrCdtTrf>
                    <GrpHdr>
                      <MsgId>%s</MsgId>
                      <CreDtTm>%s</CreDtTm>
                      <NbOfTxs>1</NbOfTxs>
                      <CtrlSum>%s</CtrlSum>
                      <SttlmInf>
                        <SttlmMtd>CLRG</SttlmMtd>
                      </SttlmInf>
                    </GrpHdr>
                    <CdtTrfTxInf>
                      <PmtId>
                        <EndToEndId>%s</EndToEndId>
                        <UETR>%s</UETR>
                      </PmtId>
                      <IntrBkSttlmAmt Ccy="EUR">%s</IntrBkSttlmAmt>
                      <IntrBkSttlmDt>2026-03-16</IntrBkSttlmDt>
                      <Dbtr>
                        <Nm>%s</Nm>
                      </Dbtr>
                      <DbtrAcct>
                        <Id>
                          <IBAN>%s</IBAN>
                        </Id>
                      </DbtrAcct>
                      <DbtrAgt>
                        <FinInstnId>
                          <BICFI>DEUTDEFF</BICFI>
                        </FinInstnId>
                      </DbtrAgt>
                      <CdtrAgt>
                        <FinInstnId>
                          <BICFI>CHASUS33XXX</BICFI>
                        </FinInstnId>
                      </CdtrAgt>
                      <Cdtr>
                        <Nm>Creditor Example</Nm>
                      </Cdtr>
                      <CdtrAcct>
                        <Id>
                          <Othr>
                            <Id>%s</Id>
                          </Othr>
                        </Id>
                      </CdtrAcct>
                    </CdtTrfTxInf>
                  </FIToFICstmrCdtTrf>
                </Document>
                """.formatted(msgId, creDtTm, ctrlSum, endToEndId, uetr, amount, dbtrName, dbtrIban, cdtrOtherId);
    }

    @Test
    void validDocumentPassesRulesAndMessageType() {
        String xml = pacs008(
                "MSG-2026-0001",
                "2026-03-15T10:15:30Z",
                "100.00",
                "100.00",
                "E2E-2026-0001",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");

        assertThatIso(xml)
                .hasMessageType(MessageType.PACS_008)
                .hasNoViolations();
    }

    @Test
    void volatileMaskingSupportsPatternsDefaultsAndYaml(@TempDir Path tempDir) throws IOException {
        String expected = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");
        String actual = pacs008(
                "MSG-2",
                "2026-03-15T12:30:00Z",
                "100.00",
                "100.00",
                "E2E-2",
                "6ba7b810-9dad-41d1-80b4-00c04fd430c8",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");

        assertThatIso(actual)
                .ignoringVolatilePaths("MsgId", "CreDtTm")
                .ignoringVolatilePaths(List.of("**/EndToEndId", "**/UETR"))
                .isSemanticallyEqualTo(expected);

        assertThatIso(actual)
                .withVolatileConfig(VolatilePathConfig.defaults())
                .isSemanticallyEqualTo(expected);

        Path yaml = tempDir.resolve("volatile.yaml");
        Files.writeString(yaml, """
                volatilePaths:
                  - GrpHdr/MsgId
                  - GrpHdr/CreDtTm
                  - "**/CdtTrfTxInf[*]/PmtId/EndToEndId"
                  - "**/CdtTrfTxInf[*]/PmtId/UETR"
                """, StandardCharsets.UTF_8);

        assertThatIso(actual)
                .withVolatileConfig(yaml)
                .isSemanticallyEqualTo(expected);
    }

    @Test
    void strictScaleRejectsTrailingZeroDifferenceWhileNormalizedScaleAcceptsIt() {
        String expected = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.0",
                "100.0",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");
        String actual = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");

        assertThatThrownBy(() -> assertThatIso(actual).strictScale().isSemanticallyEqualTo(expected))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("STRICT_SCALE")
                .hasMessageContaining("100.0")
                .hasMessageContaining("100.00");

        assertThatIso(actual)
                .normalizedScale()
                .isSemanticallyEqualTo(expected);

        assertThatIso(actual)
                .withDiffMode(DiffMode.NORMALIZED_SCALE)
                .isSemanticallyEqualTo(expected);
    }

    @Test
    void redactingPiiMasksDiffAndViolationFailureMessages() {
        String expected = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Secret",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");
        String actual = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Bob Secret",
                VALID_CREDITOR_IBAN,
                "ACCT-11223344");

        assertThatThrownBy(() -> assertThatIso(actual).redactingPii().isSemanticallyEqualTo(expected))
                .isInstanceOf(AssertionError.class)
                .satisfies(error -> {
                    String msg = error.getMessage();
                    assertThat(msg)
                            .contains("DE****3000")
                            .contains("GB****6819")
                            .contains("****7766")
                            .contains("****3344")
                            .contains("[REDACTED]")
                            .doesNotContain(VALID_DEBTOR_IBAN)
                            .doesNotContain(VALID_CREDITOR_IBAN)
                            .doesNotContain("ACCT-99887766")
                            .doesNotContain("ACCT-11223344")
                            .doesNotContain("Alice Secret")
                            .doesNotContain("Bob Secret");
                });

        String badIbanDoc = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Secret",
                INVALID_DEBTOR_IBAN,
                "ACCT-99887766");

        assertThatThrownBy(() -> assertThatIso(badIbanDoc).redactingPii().hasNoViolations())
                .isInstanceOf(AssertionError.class)
                .satisfies(error -> assertThat(error.getMessage())
                        .contains("ISO-IBAN-001")
                        .contains("DE****3001")
                        .doesNotContain(INVALID_DEBTOR_IBAN)
                        .doesNotContain("Alice Secret")
                        .doesNotContain("ACCT-99887766"));
    }

    @Test
    void hasViolationAndHasMessageTypeBehaveAsExpected() {
        String badIbanDoc = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                INVALID_DEBTOR_IBAN,
                "ACCT-99887766");

        assertThatIso(badIbanDoc)
                .hasMessageType(MessageType.PACS_008)
                .hasViolation("ISO-IBAN-001");

        assertThatThrownBy(() -> assertThatIso(badIbanDoc).hasViolation("ISO-UETR-001"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("ISO-UETR-001")
                .hasMessageContaining("ISO-IBAN-001");

        assertThatThrownBy(() -> assertThatIso(badIbanDoc).hasMessageType(MessageType.PAIN_001))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("PAIN_001")
                .hasMessageContaining("PACS_008");
    }

    @Test
    void namespacePrefixDifferenceIsIgnoredAndPathOverloadsWork(@TempDir Path tempDir) throws IOException {
        String defaultNs = pacs008(
                "MSG-1",
                "2026-03-15T10:00:00Z",
                "100.00",
                "100.00",
                "E2E-1",
                "550e8400-e29b-41d4-a716-446655440000",
                "Alice Example",
                VALID_DEBTOR_IBAN,
                "ACCT-99887766");
        String prefixedNs = """
                <?xml version="1.0" encoding="UTF-8"?>
                <p:Document xmlns:p="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <p:FIToFICstmrCdtTrf>
                    <p:GrpHdr>
                      <p:MsgId>MSG-1</p:MsgId>
                      <p:CreDtTm>2026-03-15T10:00:00Z</p:CreDtTm>
                      <p:NbOfTxs>1</p:NbOfTxs>
                      <p:CtrlSum>100.00</p:CtrlSum>
                      <p:SttlmInf>
                        <p:SttlmMtd>CLRG</p:SttlmMtd>
                      </p:SttlmInf>
                    </p:GrpHdr>
                    <p:CdtTrfTxInf>
                      <p:PmtId>
                        <p:EndToEndId>E2E-1</p:EndToEndId>
                        <p:UETR>550e8400-e29b-41d4-a716-446655440000</p:UETR>
                      </p:PmtId>
                      <p:IntrBkSttlmAmt Ccy="EUR">100.00</p:IntrBkSttlmAmt>
                      <p:IntrBkSttlmDt>2026-03-16</p:IntrBkSttlmDt>
                      <p:Dbtr>
                        <p:Nm>Alice Example</p:Nm>
                      </p:Dbtr>
                      <p:DbtrAcct>
                        <p:Id>
                          <p:IBAN>DE89370400440532013000</p:IBAN>
                        </p:Id>
                      </p:DbtrAcct>
                      <p:DbtrAgt>
                        <p:FinInstnId>
                          <p:BICFI>DEUTDEFF</p:BICFI>
                        </p:FinInstnId>
                      </p:DbtrAgt>
                      <p:CdtrAgt>
                        <p:FinInstnId>
                          <p:BICFI>CHASUS33XXX</p:BICFI>
                        </p:FinInstnId>
                      </p:CdtrAgt>
                      <p:Cdtr>
                        <p:Nm>Creditor Example</p:Nm>
                      </p:Cdtr>
                      <p:CdtrAcct>
                        <p:Id>
                          <p:Othr>
                            <p:Id>ACCT-99887766</p:Id>
                          </p:Othr>
                        </p:Id>
                      </p:CdtrAcct>
                    </p:CdtTrfTxInf>
                  </p:FIToFICstmrCdtTrf>
                </p:Document>
                """;

        Path expectedPath = tempDir.resolve("expected.xml");
        Path actualPath = tempDir.resolve("actual.xml");
        Files.writeString(expectedPath, defaultNs, StandardCharsets.UTF_8);
        Files.writeString(actualPath, prefixedNs, StandardCharsets.UTF_8);

        assertThatIso(actualPath)
                .isSemanticallyEqualTo(expectedPath)
                .isSemanticallyEqualTo(new HardenedXmlParser().parse(defaultNs));
    }
}
