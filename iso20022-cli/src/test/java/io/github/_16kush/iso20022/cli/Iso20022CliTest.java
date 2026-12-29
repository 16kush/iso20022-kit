package io.github._16kush.iso20022.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Iso20022CliTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String VALID_DEBTOR_IBAN = "DE89370400440532013000";
    private static final String VALID_CREDITOR_IBAN = "GB29NWBK60161331926819";
    private static final String INVALID_DEBTOR_IBAN = "DE89370400440532013001";

    private record CliRun(int exitCode, String stdout, String stderr) {
    }

    private static CliRun run(String... args) {
        StringWriter outBuf = new StringWriter();
        StringWriter errBuf = new StringWriter();
        int exitCode = Iso20022Cli.execute(new PrintWriter(outBuf), new PrintWriter(errBuf), args);
        return new CliRun(exitCode, outBuf.toString(), errBuf.toString());
    }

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
    void validateCleanReturnsZero(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("valid.xml");
        Files.writeString(
                file,
                pacs008(
                        "MSG-2026-0001",
                        "2026-03-15T10:15:30Z",
                        "100.00",
                        "100.00",
                        "E2E-2026-0001",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);

        CliRun result = run("validate", file.toString());

        assertThat(result.exitCode()).isEqualTo(Iso20022Cli.EXIT_OK);
        assertThat(result.stdout()).contains("OK: 1 file(s) valid");
        assertThat(result.stderr()).isEmpty();
    }

    @Test
    void validateDefectEmitsTextJsonAndSarifWithPiiRedaction(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-iban.xml");
        Files.writeString(
                file,
                pacs008(
                        "MSG-2026-0002",
                        "2026-03-15T10:15:30Z",
                        "100.00",
                        "100.00",
                        "E2E-2026-0002",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Secret",
                        INVALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);

        CliRun textRun = run("validate", "--redact-pii", file.toString());
        assertThat(textRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(textRun.stdout())
                .contains("ISO-IBAN-001")
                .contains("DE****3001")
                .doesNotContain(INVALID_DEBTOR_IBAN)
                .doesNotContain("Alice Secret")
                .doesNotContain("ACCT-99887766");

        CliRun jsonRun = run("validate", "--format", "json", "--redact-pii", file.toString());
        assertThat(jsonRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(jsonRun.stdout())
                .doesNotContain(INVALID_DEBTOR_IBAN)
                .doesNotContain("Alice Secret")
                .doesNotContain("ACCT-99887766");
        JsonNode jsonNode = MAPPER.readTree(jsonRun.stdout());
        assertThat(jsonNode.path("totalViolations").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(jsonNode.path("files").get(0).path("violations").get(0).path("ruleId").asText())
                .isEqualTo("ISO-IBAN-001");

        CliRun sarifRun = run("validate", "--format", "sarif", "--redact-pii", file.toString());
        assertThat(sarifRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(sarifRun.stdout())
                .contains("DE****3001")
                .doesNotContain(INVALID_DEBTOR_IBAN)
                .doesNotContain("Alice Secret")
                .doesNotContain("ACCT-99887766");

        JsonNode sarif = MAPPER.readTree(sarifRun.stdout());
        assertThat(sarif.path("$schema").asText()).isEqualTo("https://json.schemastore.org/sarif-2.1.0.json");
        assertThat(sarif.path("version").asText()).isEqualTo("2.1.0");
        JsonNode runNode = sarif.path("runs").get(0);
        assertThat(runNode.path("tool").path("driver").path("name").asText()).isEqualTo("iso20022-kit");
        assertThat(runNode.path("tool").path("driver").path("version").asText()).isEqualTo("0.1.0");
        assertThat(runNode.path("tool").path("driver").path("rules").size()).isEqualTo(15);
        JsonNode firstResult = runNode.path("results").get(0);
        assertThat(firstResult.path("ruleId").asText()).isEqualTo("ISO-IBAN-001");
        assertThat(firstResult.path("level").asText()).isEqualTo("error");
        assertThat(firstResult.path("locations").get(0).path("logicalLocations").get(0).path("kind").asText())
                .isEqualTo("element");
        assertThat(firstResult.path("properties").path("snippet").asText()).isEqualTo("DE****3001");
    }

    @Test
    void validateXxePayloadReturnsExitOne(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("xxe.xml");
        Files.writeString(file, """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE Document [
                  <!ENTITY xxe SYSTEM "file:///etc/passwd">
                ]>
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <FIToFICstmrCdtTrf>
                    <GrpHdr><MsgId>&xxe;</MsgId></GrpHdr>
                  </FIToFICstmrCdtTrf>
                </Document>
                """, StandardCharsets.UTF_8);

        CliRun result = run("validate", file.toString());

        assertThat(result.exitCode()).isEqualTo(Iso20022Cli.EXIT_ERROR);
        assertThat(result.stderr()).isNotBlank();
    }

    @Test
    void diffEqualWithVolatileConfigReturnsZero(@TempDir Path tempDir) throws IOException {
        Path expected = tempDir.resolve("expected.xml");
        Path actual = tempDir.resolve("actual.xml");
        Path yaml = tempDir.resolve("volatile.yaml");

        Files.writeString(
                expected,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);
        Files.writeString(
                actual,
                pacs008(
                        "MSG-2",
                        "2026-03-15T11:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-2",
                        "6ba7b810-9dad-41d1-80b4-00c04fd430c8",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);
        Files.writeString(yaml, """
                volatilePaths:
                  - MsgId
                  - CreDtTm
                  - EndToEndId
                """, StandardCharsets.UTF_8);

        CliRun result = run(
                "diff",
                "--volatile-config", yaml.toString(),
                "--ignore", "UETR",
                expected.toString(),
                actual.toString());

        assertThat(result.exitCode()).isEqualTo(Iso20022Cli.EXIT_OK);
        assertThat(result.stdout()).startsWith("EQUAL");
    }

    @Test
    void diffStrictVsNormalizedScale(@TempDir Path tempDir) throws IOException {
        Path expected = tempDir.resolve("expected.xml");
        Path actual = tempDir.resolve("actual.xml");

        Files.writeString(
                expected,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.0",
                        "100.0",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);
        Files.writeString(
                actual,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);

        CliRun strictRun = run("diff", "--strict-scale", expected.toString(), actual.toString());
        assertThat(strictRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(strictRun.stdout()).contains("100.0").contains("100.00");

        CliRun normalizedRun = run("diff", "--normalized-scale", expected.toString(), actual.toString());
        assertThat(normalizedRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_OK);
        assertThat(normalizedRun.stdout()).startsWith("EQUAL");
    }

    @Test
    void diffWithRedactPiiMasksTextAndJson(@TempDir Path tempDir) throws IOException {
        Path expected = tempDir.resolve("expected.xml");
        Path actual = tempDir.resolve("actual.xml");

        Files.writeString(
                expected,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Secret",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);
        Files.writeString(
                actual,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Bob Secret",
                        VALID_CREDITOR_IBAN,
                        "ACCT-11223344"),
                StandardCharsets.UTF_8);

        CliRun textRun = run("diff", "--redact-pii", expected.toString(), actual.toString());
        assertThat(textRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(textRun.stdout())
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

        CliRun jsonRun = run("diff", "--format", "JSON", "--redact-pii", expected.toString(), actual.toString());
        assertThat(jsonRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_VIOLATIONS);
        assertThat(jsonRun.stdout())
                .doesNotContain(VALID_DEBTOR_IBAN)
                .doesNotContain(VALID_CREDITOR_IBAN)
                .doesNotContain("ACCT-99887766")
                .doesNotContain("ACCT-11223344")
                .doesNotContain("Alice Secret")
                .doesNotContain("Bob Secret");
        JsonNode jsonNode = MAPPER.readTree(jsonRun.stdout());
        assertThat(jsonNode.path("equal").asBoolean()).isFalse();
        assertThat(jsonNode.path("deltaCount").asInt()).isEqualTo(3);
    }

    @Test
    void diffMissingFileAndBadYamlReturnExitOne(@TempDir Path tempDir) throws IOException {
        Path valid = tempDir.resolve("valid.xml");
        Path missing = tempDir.resolve("does-not-exist.xml");
        Path badYaml = tempDir.resolve("bad.yaml");

        Files.writeString(
                valid,
                pacs008(
                        "MSG-1",
                        "2026-03-15T10:00:00Z",
                        "100.00",
                        "100.00",
                        "E2E-1",
                        "550e8400-e29b-41d4-a716-446655440000",
                        "Alice Example",
                        VALID_DEBTOR_IBAN,
                        "ACCT-99887766"),
                StandardCharsets.UTF_8);
        Files.writeString(badYaml, "unknownKey: [1, 2, 3]\n", StandardCharsets.UTF_8);

        CliRun missingRun = run("diff", valid.toString(), missing.toString());
        assertThat(missingRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_ERROR);
        assertThat(missingRun.stderr()).isNotBlank();

        CliRun badYamlRun = run(
                "diff",
                "--volatile-config", badYaml.toString(),
                valid.toString(),
                valid.toString());
        assertThat(badYamlRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_ERROR);
        assertThat(badYamlRun.stderr()).isNotBlank();

        CliRun unsafeYamlRun = run(
                "diff",
                "--volatile-config",
                Files.writeString(tempDir.resolve("unsafe.yaml"),
                        "volatilePaths:\n  - !!java.lang.ProcessBuilder [\"ls\"]\n",
                        StandardCharsets.UTF_8).toString(),
                valid.toString(),
                valid.toString());
        assertThat(unsafeYamlRun.exitCode()).isEqualTo(Iso20022Cli.EXIT_ERROR);
        assertThat(unsafeYamlRun.stderr()).isNotBlank();
    }

    @Test
    void validateManifestWithoutXsdDirReturnsExitOne(@TempDir Path tempDir) throws IOException {
        Path valid = tempDir.resolve("valid.xml");
        Path manifest = tempDir.resolve("manifest.sha256");
        Files.writeString(valid, "<Document/>", StandardCharsets.UTF_8);
        Files.writeString(manifest, "", StandardCharsets.UTF_8);

        CliRun result = run("validate", "--xsd-manifest", manifest.toString(), valid.toString());
        assertThat(result.exitCode()).isEqualTo(Iso20022Cli.EXIT_ERROR);
        assertThat(result.stderr()).contains("--xsd-dir");
    }
}
