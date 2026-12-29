package io.github._16kush.iso20022.core.redact;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.iso20022.core.model.CanonicalEntry;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PiiRedactorTest {
    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void masksIbansLongAndShortAndIndexedPaths() {
        String ibanPath = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN";
        assertThat(redactor.isSensitivePath(ibanPath)).isTrue();
        assertThat(redactor.redactValue(ibanPath, "DE89370400440532013000")).isEqualTo("DE****3000");
        assertThat(redactor.redactValue(ibanPath, "DE89370")).isEqualTo("DE****9370");
        assertThat(redactor.redactValue(ibanPath, "DE8937")).isEqualTo("****");
        assertThat(redactor.redactValue(ibanPath, "DE12")).isEqualTo("****");
        assertThat(redactor.redactValue(ibanPath, "  GB29NWBK60161331926819  ")).isEqualTo("GB****6819");
        assertThat(redactor.redactValue("/Document/CdtTrfTxInf[2]/DbtrAcct/Id/IBAN[1]", "FR1420041010050500013M02606"))
            .isEqualTo("FR****2606");
    }

    @Test
    void masksAccountIdsForOthrAndAccountContainers() {
        String othrPath = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/DbtrAcct/Id/Othr/Id";
        String cdtrAcctId = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id";
        String genericAcctId = "/Document/BkToCstmrStmt/Stmt[1]/Acct/Id";
        String orgOthrId = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/Cdtr/Id/OrgId/Othr/Id";

        assertThat(redactor.isSensitivePath(othrPath)).isTrue();
        assertThat(redactor.isSensitivePath(cdtrAcctId)).isTrue();
        assertThat(redactor.isSensitivePath(genericAcctId)).isTrue();
        assertThat(redactor.isSensitivePath(orgOthrId)).isTrue();

        assertThat(redactor.redactValue(othrPath, "9876543210")).isEqualTo("****3210");
        assertThat(redactor.redactValue(cdtrAcctId, "12345")).isEqualTo("****2345");
        assertThat(redactor.redactValue(genericAcctId, "1234")).isEqualTo("****");
        assertThat(redactor.redactValue(orgOthrId, "99")).isEqualTo("****");
        assertThat(redactor.redactValue(othrPath, "  ACC-007788  ")).isEqualTo("****7788");
    }

    @Test
    void masksPartyNamesAndPostalAddressFields() {
        for (String suffix : new String[] {"Nm", "AdrLine", "StrtNm", "BldgNb", "PstCd", "TwnNm"}) {
            String path = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/Cdtr/PstlAdr/" + suffix + "[1]";
            assertThat(redactor.isSensitivePath(path)).as("path %s", path).isTrue();
            assertThat(redactor.redactValue(path, "Example Value")).isEqualTo("[REDACTED]");
        }
    }

    @Test
    void passesThroughNonSensitiveFieldsUnchanged() {
        String[] paths = {
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt",
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAgt/FinInstnId/BICFI",
            "/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId",
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/EndToEndId"
        };
        String[] values = {"100.50", "DEUTDEFF500", "MSG-2026-0001", "E2E-001"};

        for (int i = 0; i < paths.length; i++) {
            assertThat(redactor.isSensitivePath(paths[i])).isFalse();
            assertThat(redactor.redactValue(paths[i], values[i])).isEqualTo(values[i]);
            CanonicalEntry entry = new CanonicalEntry(paths[i], values[i], Map.of("Ccy", "EUR"));
            assertThat(redactor.redact(entry)).isSameAs(entry);
        }
    }

    @Test
    void redactEntryReturnsMaskedCopyForSensitivePaths() {
        CanonicalEntry entry = new CanonicalEntry(
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN",
            "DE89370400440532013000",
            Map.of()
        );
        CanonicalEntry redacted = redactor.redact(entry);
        assertThat(redacted).isNotSameAs(entry);
        assertThat(redacted.path()).isEqualTo(entry.path());
        assertThat(redacted.value()).isEqualTo("DE****3000");
        assertThat(redactor.redact(null)).isNull();
    }

    @Test
    void redactSnippetRedactsAndTruncatesTo120Characters() {
        String longValue = "X".repeat(150);
        String nonSensitive = "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd[1]";
        String snippet = redactor.redactSnippet(nonSensitive, longValue);
        assertThat(snippet).hasSize(120);
        assertThat(snippet).endsWith("...");
        assertThat(snippet).isEqualTo("X".repeat(117) + "...");

        String exact120 = "Y".repeat(120);
        assertThat(redactor.redactSnippet(nonSensitive, exact120)).isEqualTo(exact120);

        assertThat(redactor.redactSnippet(
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/CdtrAcct/Id/IBAN",
            "DE89370400440532013000"
        )).isEqualTo("DE****3000");
        assertThat(redactor.redactSnippet(nonSensitive, null)).isNull();
    }

    @Test
    void redactXmlTextHandlesNamespacesContainersSelfClosingTagsAndBareIbans() {
        String xml = """
            <p:Document xmlns:p="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
              <p:GrpHdr><p:MsgId>MSG-001</p:MsgId></p:GrpHdr>
              <p:CdtTrfTxInf>
                <p:IntrBkSttlmAmt Ccy="EUR">100.00</p:IntrBkSttlmAmt>
                <p:CdtrAgt><p:FinInstnId><p:BICFI>DEUTDEFF500</p:BICFI></p:FinInstnId></p:CdtrAgt>
                <p:Cdtr>
                  <p:Nm>Alice Example</p:Nm>
                  <p:PstlAdr>
                    <p:StrtNm>Main Street</p:StrtNm>
                    <p:BldgNb>12A</p:BldgNb>
                    <p:PstCd>10115</p:PstCd>
                    <p:TwnNm>Berlin</p:TwnNm>
                    <p:AdrLine>Suite 4</p:AdrLine>
                  </p:PstlAdr>
                </p:Cdtr>
                <p:CdtrAcct><p:Id><p:IBAN>DE89370400440532013000</p:IBAN></p:Id></p:CdtrAcct>
                <p:DbtrAcct>
                  <p:Othr attr="x"/>
                  <p:Id><p:Othr><p:Id>ACC987654</p:Id></p:Othr></p:Id>
                </p:DbtrAcct>
                <p:Acct><p:Id>12345678</p:Id></p:Acct>
              </p:CdtTrfTxInf>
            </p:Document>
            """;

        String redacted = redactor.redactXmlText(xml);
        assertThat(redacted)
            .contains("<p:MsgId>MSG-001</p:MsgId>")
            .contains("<p:IntrBkSttlmAmt Ccy=\"EUR\">100.00</p:IntrBkSttlmAmt>")
            .contains("<p:BICFI>DEUTDEFF500</p:BICFI>")
            .contains("<p:Nm>[REDACTED]</p:Nm>")
            .contains("<p:StrtNm>[REDACTED]</p:StrtNm>")
            .contains("<p:BldgNb>[REDACTED]</p:BldgNb>")
            .contains("<p:PstCd>[REDACTED]</p:PstCd>")
            .contains("<p:TwnNm>[REDACTED]</p:TwnNm>")
            .contains("<p:AdrLine>[REDACTED]</p:AdrLine>")
            .contains("<p:IBAN>DE****3000</p:IBAN>")
            .contains("<p:Id>****7654</p:Id>")
            .contains("<p:Id>****5678</p:Id>")
            .doesNotContain("Alice Example")
            .doesNotContain("Main Street")
            .doesNotContain("DE89370400440532013000")
            .doesNotContain("ACC987654");

        String message = "Invalid IBAN check digits for GB29NWBK60161331926819 and DE89370400440532013000";
        assertThat(redactor.redactXmlText(message))
            .isEqualTo("Invalid IBAN check digits for GB****6819 and DE****3000");
        assertThat(redactor.redactXmlText(null)).isNull();
        assertThat(redactor.redactXmlText("")).isEmpty();
    }
}
