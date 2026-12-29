package io.github._16kush.iso20022.core.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import io.github._16kush.iso20022.core.xml.XsdValidator;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PublicRulesTest {

    private static final String PACS008_NS = "urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08";
    private static final String PAIN001_NS = "urn:iso:std:iso:20022:tech:xsd:pain.001.001.09";

    private final HardenedXmlParser parser = new HardenedXmlParser();
    private final RuleEngine engine = new RuleEngine();

    @Test
    void publicRulesContainFifteenUniqueRulesWithSpecReferences() {
        List<IsoRule> rules = PublicRules.all();
        assertThat(rules).hasSize(15);

        Set<String> ids = rules.stream().map(r -> r.metadata().id()).collect(Collectors.toSet());
        assertThat(ids).hasSize(15);

        assertThat(engine.ruleMetadata()).allSatisfy(meta -> {
            assertThat(meta.title()).isNotBlank();
            assertThat(meta.specReference()).isNotBlank();
            assertThat(meta.description()).isNotBlank();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"pacs.008.xml", "pacs.009.xml", "pain.001.xml"})
    void validFixturesPassAllPublicRules(String fixture) {
        CanonicalDocument doc = parseFixture(fixture);
        assertThat(engine.validate(doc)).isEmpty();
    }

    @Test
    void detectsUsdThreeDecimalsDefectFixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs008-usd-3-decimals.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-CCY-002");
        assertThat(violations.get(0).severity()).isEqualTo(Severity.ERROR);
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt");
    }

    @Test
    void detectsJpyTwoDecimalsDefectFixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs008-jpy-2-decimals.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-CCY-002");
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt");
    }

    @Test
    void detectsCtrlSumMismatchFixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs008-bad-ctrlsum.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-HDR-004");
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/GrpHdr/CtrlSum");
    }

    @Test
    void detectsNbOfTxsMismatchFixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs008-bad-nboftxs.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-HDR-003");
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/GrpHdr/NbOfTxs");
    }

    @Test
    void detectsIbanMod97DefectAndRedactsPii() {
        CanonicalDocument doc = parseFixture("pacs008-bad-iban-mod97.xml");
        List<Violation> raw = engine.validate(doc);
        assertThat(raw).hasSize(1);
        assertThat(raw.get(0).ruleId()).isEqualTo("ISO-IBAN-001");
        assertThat(raw.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/DbtrAcct/Id/IBAN");
        assertThat(raw.get(0).message()).doesNotContain("DE89370400440532010300");

        List<Violation> redacted = engine.validate(doc, new PiiRedactor());
        assertThat(redacted).hasSize(1);
        assertThat(redacted.get(0).message()).doesNotContain("DE89370400440532010300");
        assertThat(redacted.get(0).snippet()).isEqualTo("DE****0300");
    }

    @Test
    void detectsBadLeiAndBicInPacs009Fixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs009-bad-lei-bic.xml"));
        assertThat(violations).extracting(Violation::ruleId)
                .containsExactlyInAnyOrder("ISO-BIC-001", "ISO-LEI-001");
        assertThat(violations).extracting(Violation::xpath)
                .containsExactlyInAnyOrder(
                        "/Document/FICdtTrf/CdtTrfTxInf[1]/Dbtr/FinInstnId/BICFI",
                        "/Document/FICdtTrf/CdtTrfTxInf[1]/Dbtr/FinInstnId/LEI");
    }

    @Test
    void detectsUuidV1UetrFixture() {
        List<Violation> violations = engine.validate(parseFixture("pacs008-bad-uetr.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-UETR-001");
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/UETR");
    }

    @Test
    void detectsImpossibleCalendarDateFixture() {
        List<Violation> violations = engine.validate(parseFixture("pain001-impossible-date.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-DT-001");
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/CstmrCdtTrfInitn/PmtInf[1]/ReqdExctnDt/Dt");
    }

    @Test
    void warnsOnMixedCurrencyCtrlSumWithoutDuplicateCtrlSumError() {
        List<Violation> violations = engine.validate(parseFixture("pain001-mixed-ccy-ctrlsum.xml"));
        assertThat(violations).hasSize(1);
        assertThat(violations.get(0).ruleId()).isEqualTo("ISO-CCY-003");
        assertThat(violations.get(0).severity()).isEqualTo(Severity.WARNING);
        assertThat(violations.get(0).xpath())
                .isEqualTo("/Document/CstmrCdtTrfInitn/GrpHdr/CtrlSum");
    }

    @Test
    void messageNamespaceRuleRejectsUnsupportedNamespaceAndWrongRoot() {
        CanonicalDocument doc = new CanonicalDocument(
                null,
                "urn:example:unsupported:1.0",
                List.of(entry("/OtherRoot/GrpHdr/MsgId", "M1")));
        List<Violation> violations = engine.validate(doc);
        assertThat(violations)
                .filteredOn(v -> v.ruleId().equals("ISO-MSG-001"))
                .hasSize(2);
    }

    @Test
    void headerRulesCheckMsgIdLengthCreDtTmOffsetAndStrictCalendar() {
        CanonicalDocument doc = minimalPacs008(
                "A".repeat(36),
                "2026-02-30T10:00:00Z",
                "0",
                "10.00",
                "10.00",
                "EUR",
                "2026-06-15",
                "E2E-1");
        assertThat(idsFor(doc)).contains("ISO-HDR-001", "ISO-HDR-002", "ISO-HDR-003");

        CanonicalDocument localDateTime = minimalPacs008(
                "A".repeat(35),
                "2026-06-15T10:00:00",
                "1",
                "10.00",
                "10.00",
                "EUR",
                "2026-06-15",
                "E2E-1");
        assertThat(idsFor(localDateTime)).containsExactly("ISO-HDR-002");

        CanonicalDocument leadingZeroCount = minimalPacs008(
                "MSG-OK",
                "2026-06-15T10:00:00+05:30",
                "01",
                "10.00",
                "10.00",
                "EUR",
                "2026-06-15",
                "E2E-1");
        assertThat(idsFor(leadingZeroCount)).containsExactly("ISO-HDR-003");
    }

    @Test
    void pain001ChecksPerPmtInfNbOfTxsAndCtrlSum() {
        CanonicalDocument doc = new CanonicalDocument(
                MessageType.PAIN_001,
                PAIN001_NS,
                List.of(
                        entry("/Document/CstmrCdtTrfInitn/GrpHdr/MsgId", "MSG-PAIN-EDGE"),
                        entry("/Document/CstmrCdtTrfInitn/GrpHdr/CreDtTm", "2026-06-15T08:00:00Z"),
                        entry("/Document/CstmrCdtTrfInitn/GrpHdr/NbOfTxs", "2"),
                        entry("/Document/CstmrCdtTrfInitn/GrpHdr/CtrlSum", "300.00"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[1]/NbOfTxs", "2"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[1]/CtrlSum", "100.01"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[1]/ReqdExctnDt/Dt", "2024-02-29"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[1]/CdtTrfTxInf[1]/PmtId/EndToEndId", "E1"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[1]/CdtTrfTxInf[1]/Amt/InstdAmt", "100.00",
                                Map.of("Ccy", "EUR")),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[2]/NbOfTxs", "1"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[2]/CtrlSum", "200.00"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[2]/ReqdExctnDt/Dt", "2024-02-29"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[2]/CdtTrfTxInf[1]/PmtId/EndToEndId", "E2"),
                        entry("/Document/CstmrCdtTrfInitn/PmtInf[2]/CdtTrfTxInf[1]/Amt/InstdAmt", "200.00",
                                Map.of("Ccy", "EUR"))));
        List<Violation> violations = engine.validate(doc);
        assertThat(violations).extracting(Violation::ruleId, Violation::xpath)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(
                                "ISO-HDR-003", "/Document/CstmrCdtTrfInitn/PmtInf[1]/NbOfTxs"),
                        org.assertj.core.groups.Tuple.tuple(
                                "ISO-HDR-004", "/Document/CstmrCdtTrfInitn/PmtInf[1]/CtrlSum"));
    }

    @Test
    void currencyPrecisionHandlesKwdEurAndNonDecimalCurrencies() {
        assertThat(idsFor(minimalPacs008(
                "KWD-OK", "2026-06-15T10:00:00Z", "1", "10.125", "10.125", "KWD", "2026-06-15", "E1")))
                .isEmpty();
        assertThat(idsFor(minimalPacs008(
                "KWD-BAD", "2026-06-15T10:00:00Z", "1", "10.1255", "10.1255", "KWD", "2026-06-15", "E1")))
                .containsExactly("ISO-CCY-002");
        assertThat(idsFor(minimalPacs008(
                "EUR-TRAIL", "2026-06-15T10:00:00Z", "1", "10.000", "10.000", "EUR", "2026-06-15", "E1")))
                .containsExactly("ISO-CCY-002");
        assertThat(idsFor(minimalPacs008(
                "XXX-SKIP", "2026-06-15T10:00:00Z", "1", "10.1234", "10.1234", "XXX", "2026-06-15", "E1")))
                .isEmpty();
        assertThat(idsFor(minimalPacs008(
                "CCY-BAD", "2026-06-15T10:00:00Z", "1", "10.00", "10.00", "ZZZ", "2026-06-15", "E1")))
                .containsExactly("ISO-CCY-001");
    }

    @Test
    void amountFormatRejectsScientificNotationZeroAndNegativeAndSkipsDuplicateCtrlSum() {
        assertThat(idsFor(minimalPacs008(
                "AMT-SCI", "2026-06-15T10:00:00Z", "1", "100.00", "1e2", "EUR", "2026-06-15", "E1")))
                .containsExactly("ISO-AMT-001");
        assertThat(idsFor(minimalPacs008(
                "AMT-ZERO", "2026-06-15T10:00:00Z", "1", "0", "0", "EUR", "2026-06-15", "E1")))
                .containsExactly("ISO-AMT-001", "ISO-AMT-001");
        assertThat(idsFor(minimalPacs008(
                "AMT-NEG", "2026-06-15T10:00:00Z", "1", "10.00", "-10.00", "EUR", "2026-06-15", "E1")))
                .containsExactly("ISO-AMT-001");
        assertThat(idsFor(minimalPacs008(
                "AMT-PLUS", "2026-06-15T10:00:00Z", "1", "10.00", "+10.00", "EUR", "2026-06-15", "E1")))
                .containsExactly("ISO-AMT-001");
    }

    @Test
    void leapYearAndNonLeapYearDatesAndUppercaseUuidAreCheckedStrictly() {
        assertThat(idsFor(minimalPacs008(
                "DT-LEAP", "2026-06-15T10:00:00Z", "1", "10.00", "10.00", "EUR", "2024-02-29", "E1")))
                .isEmpty();
        assertThat(idsFor(minimalPacs008(
                "DT-NONLEAP", "2026-06-15T10:00:00Z", "1", "10.00", "10.00", "EUR", "2026-02-29", "E1")))
                .containsExactly("ISO-DT-001");

        CanonicalDocument upperUetr = new CanonicalDocument(
                MessageType.PACS_008,
                PACS008_NS,
                List.of(
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-UETR"),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm", "2026-06-15T10:00:00Z"),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/NbOfTxs", "1"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/EndToEndId", "E1"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/UETR",
                                "9F1C2E7A-4B8D-4F6A-9C3E-1A2B3C4D5E6F"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "10.00",
                                Map.of("Ccy", "EUR"))));
        assertThat(idsFor(upperUetr)).containsExactly("ISO-UETR-001");
    }

    @Test
    void checksIbanCountryLengthBicAliasAndTransactionIdConstraints() {
        CanonicalDocument doc = new CanonicalDocument(
                MessageType.PACS_008,
                PACS008_NS,
                List.of(
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-IDS"),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm", "2026-06-15T10:00:00Z"),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/NbOfTxs", "1"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/InstrId", "I".repeat(36)),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/TxId", " "),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "10.00",
                                Map.of("Ccy", "EUR")),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/DbtrAcct/Id/IBAN",
                                "DE893704004405320130"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN",
                                "ZZ89370400440532013000"),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/DbtrAgt/FinInstnId/BIC",
                                "SHORT7")));
        assertThat(idsFor(doc)).containsExactlyInAnyOrder(
                "ISO-TX-001", "ISO-TX-001", "ISO-TX-001", "ISO-IBAN-001", "ISO-IBAN-001", "ISO-BIC-001");
    }

    @Test
    void mapsXsdValidationErrorToViolation() {
        XsdValidator.XsdValidationError err =
                new XsdValidator.XsdValidationError("ISO-XSD-001", "Unexpected element Foo", 12, 7);
        Violation mapped = RuleEngine.fromXsdError(err);
        assertThat(mapped.ruleId()).isEqualTo("ISO-XSD-001");
        assertThat(mapped.severity()).isEqualTo(Severity.ERROR);
        assertThat(mapped.xpath()).isEqualTo("line:12:col:7");
        assertThat(mapped.message()).isEqualTo("Unexpected element Foo");
        assertThat(mapped.specReference()).isEqualTo("User-supplied XSD");
    }

    private CanonicalDocument parseFixture(String name) {
        String resource = "/fixtures/" + name;
        try (InputStream in = PublicRulesTest.class.getResourceAsStream(resource)) {
            assertThat(in).as("Fixture resource %s", resource).isNotNull();
            return parser.parse(in);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read fixture " + name, ex);
        }
    }

    private List<String> idsFor(CanonicalDocument doc) {
        return engine.validate(doc).stream().map(Violation::ruleId).toList();
    }

    private static CanonicalDocument minimalPacs008(
            String msgId,
            String creDtTm,
            String nbOfTxs,
            String ctrlSum,
            String amount,
            String ccy,
            String sttlmDt,
            String endToEndId) {
        return new CanonicalDocument(
                MessageType.PACS_008,
                PACS008_NS,
                List.of(
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", msgId),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm", creDtTm),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/NbOfTxs", nbOfTxs),
                        entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CtrlSum", ctrlSum),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/EndToEndId", endToEndId),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", amount,
                                Map.of("Ccy", ccy)),
                        entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmDt", sttlmDt)));
    }

    private static CanonicalEntry entry(String path, String value) {
        return new CanonicalEntry(path, value, Map.of());
    }

    private static CanonicalEntry entry(String path, String value, Map<String, String> attrs) {
        return new CanonicalEntry(path, value, attrs);
    }
}
