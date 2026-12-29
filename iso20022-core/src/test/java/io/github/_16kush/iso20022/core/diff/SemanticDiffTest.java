package io.github._16kush.iso20022.core.diff;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SemanticDiffTest {
    private static final String NS = "urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08";

    @Test
    void distinguishesStrictScaleFromNormalizedScale() {
        CanonicalDocument expected = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "100.0", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt", "100", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[3]/IntrBkSttlmAmt", "1e2", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-1", Map.of())
        );
        CanonicalDocument actual = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "100.00", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt", "100.00", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[3]/IntrBkSttlmAmt", "100", Map.of("Ccy", "USD")),
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-01", Map.of())
        );

        DiffResult strict = SemanticDiff.diff(expected, actual);
        assertThat(strict.isEqual()).isFalse();
        assertThat(strict.mode()).isEqualTo(DiffMode.STRICT_SCALE);
        assertThat(strict.deltas()).hasSize(4);

        DiffResult normalized = SemanticDiff.diff(expected, actual, VolatilePathConfig.empty(), DiffMode.NORMALIZED_SCALE);
        assertThat(normalized.deltas()).containsExactly(
            new DiffDelta(DeltaKind.CHANGED, "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[3]/IntrBkSttlmAmt", "1e2", "100", ""),
            new DiffDelta(DeltaKind.CHANGED, "/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-1", "MSG-01", "")
        );
    }

    @Test
    void preservesMultiplicityForExtraAndReorderedLegs() {
        CanonicalDocument oneLeg = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "25.00", Map.of("Ccy", "EUR"))
        );
        CanonicalDocument twoLegs = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "25.00", Map.of("Ccy", "EUR")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt", "75.00", Map.of("Ccy", "EUR"))
        );

        DiffResult added = SemanticDiff.diff(oneLeg, twoLegs);
        assertThat(added.deltas()).containsExactly(
            new DiffDelta(
                DeltaKind.ADDED,
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt",
                null,
                "75.00",
                ""
            )
        );

        DiffResult removed = SemanticDiff.diff(twoLegs, oneLeg);
        assertThat(removed.deltas()).containsExactly(
            new DiffDelta(
                DeltaKind.REMOVED,
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt",
                "75.00",
                null,
                ""
            )
        );

        CanonicalDocument reordered = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "75.00", Map.of("Ccy", "EUR")),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt", "25.00", Map.of("Ccy", "EUR"))
        );
        DiffResult swap = SemanticDiff.diff(twoLegs, reordered);
        assertThat(swap.deltas()).hasSize(2);
        assertThat(swap.deltas().get(0).expectedValue()).isEqualTo("25.00");
        assertThat(swap.deltas().get(0).actualValue()).isEqualTo("75.00");
        assertThat(swap.deltas().get(1).expectedValue()).isEqualTo("75.00");
        assertThat(swap.deltas().get(1).actualValue()).isEqualTo("25.00");
    }

    @Test
    void comparesRepeatedEntriesAtSamePathPositionByPosition() {
        CanonicalDocument expected = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd", "INV-1", Map.of())
        );
        CanonicalDocument actual = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd", "INV-1", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd", "INV-2", Map.of())
        );

        DiffResult result = SemanticDiff.diff(expected, actual);
        assertThat(result.deltas()).containsExactly(
            new DiffDelta(
                DeltaKind.ADDED,
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd",
                null,
                "INV-2",
                "occurrence 2"
            )
        );
    }

    @Test
    void detectsAttributeChangesAndIgnoresVolatilePaths() {
        CanonicalDocument expected = doc(
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-A", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm", "2026-12-29T10:00:00Z", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "100.00", Map.of("Ccy", "USD"))
        );
        CanonicalDocument actual = doc(
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId", "MSG-B", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm", "2026-12-29T11:00:00Z", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "100.00", Map.of("Ccy", "EUR"))
        );

        DiffResult result = SemanticDiff.diff(expected, actual, VolatilePathConfig.defaults(), DiffMode.STRICT_SCALE);
        assertThat(result.ignoredPaths()).containsExactly(
            "/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm",
            "/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId"
        );
        assertThat(result.deltas()).containsExactly(
            new DiffDelta(
                DeltaKind.ATTRIBUTE_CHANGED,
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt",
                "USD",
                "EUR",
                "attribute Ccy"
            )
        );
    }

    @Test
    void sortsDeltasDeterministicallyAndFormatsWithRedaction() {
        CanonicalDocument expected = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN", "DE89370400440532013000", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/Cdtr/Nm", "Alice Example", Map.of())
        );
        CanonicalDocument actual = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN", "GB29NWBK60161331926819", Map.of()),
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/Cdtr/Nm", "Bob Example", Map.of())
        );

        DiffResult result = SemanticDiff.diff(expected, actual);
        assertThat(result.deltas())
            .extracting(DiffDelta::path)
            .containsExactly(
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/Cdtr/Nm",
                "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN"
            );

        String formatted = result.format(new PiiRedactor());
        assertThat(formatted)
            .contains("[REDACTED]")
            .contains("DE****3000")
            .contains("GB****6819")
            .doesNotContain("Alice Example")
            .doesNotContain("Bob Example")
            .doesNotContain("DE89370400440532013000")
            .doesNotContain("GB29NWBK60161331926819");
    }

    @Test
    void equalDocumentsFormatAsNoDifferences() {
        CanonicalDocument doc = doc(
            entry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt", "10.00", Map.of("Ccy", "EUR"))
        );
        DiffResult result = SemanticDiff.diff(doc, doc);
        assertThat(result.isEqual()).isTrue();
        assertThat(result.format(new PiiRedactor())).contains("No differences found.");
    }

    private static CanonicalDocument doc(CanonicalEntry... entries) {
        return new CanonicalDocument(MessageType.PACS_008, NS, List.of(entries));
    }

    private static CanonicalEntry entry(String path, String value, Map<String, String> attrs) {
        return new CanonicalEntry(path, value, attrs);
    }
}
