package io.github._16kush.iso20022.core.xml;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import io.github._16kush.iso20022.core.model.MessageType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CanonicalExtractorTest {
    private final HardenedXmlParser parser = new HardenedXmlParser();

    @Test
    void stripsPrefixesTrimsWhitespacePreservesScaleAndMultiplicity() {
        String xml = """
                <p:Document xmlns:p="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <!-- comment should be ignored -->
                  <?target ignored-pi?>
                  <p:FIToFICstmrCdtTrf>
                    <p:GrpHdr>
                      <p:MsgId>  MSG-001\t\n</p:MsgId>
                    </p:GrpHdr>
                    <p:CdtTrfTxInf>
                      <p:IntrBkSttlmAmt Ccy="EUR"> 100.0 </p:IntrBkSttlmAmt>
                      <p:RmtInf>
                        <p:Ustrd>Invoice 1</p:Ustrd>
                      </p:RmtInf>
                    </p:CdtTrfTxInf>
                    <p:CdtTrfTxInf>
                      <p:IntrBkSttlmAmt Ccy="USD">100.00</p:IntrBkSttlmAmt>
                      <p:RmtInf>
                        <p:Ustrd>Invoice 2a</p:Ustrd>
                        <p:Ustrd>Invoice 2b</p:Ustrd>
                      </p:RmtInf>
                    </p:CdtTrfTxInf>
                  </p:FIToFICstmrCdtTrf>
                </p:Document>
                """;

        CanonicalDocument doc = parser.parse(xml);
        assertThat(doc.messageType()).contains(MessageType.PACS_008);
        assertThat(doc.namespaceUri()).isEqualTo("urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08");

        assertThat(doc.valuesAt("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId")).containsExactly("MSG-001");

        CanonicalEntry leg1Amt = doc.firstEntry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/IntrBkSttlmAmt")
                .orElseThrow();
        CanonicalEntry leg2Amt = doc.firstEntry("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/IntrBkSttlmAmt")
                .orElseThrow();

        assertThat(leg1Amt.value()).isEqualTo("100.0");
        assertThat(leg1Amt.attributes()).containsExactlyEntriesOf(Map.of("Ccy", "EUR"));
        assertThat(leg2Amt.value()).isEqualTo("100.00");
        assertThat(leg2Amt.attributes()).containsExactlyEntriesOf(Map.of("Ccy", "USD"));

        assertThat(doc.valuesAt("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/RmtInf/Ustrd[1]"))
                .containsExactly("Invoice 1");
        assertThat(doc.valuesAt("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/RmtInf/Ustrd[1]"))
                .containsExactly("Invoice 2a");
        assertThat(doc.valuesAt("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/RmtInf/Ustrd[2]"))
                .containsExactly("Invoice 2b");
    }

    @Test
    void indexesRepeatedPmtInfAndArbitraryRepeatedSiblings() {
        String xml = """
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09">
                  <CstmrCdtTrfInitn>
                    <PmtInf>
                      <PmtInfId>PMT-1</PmtInfId>
                      <Tag>A</Tag>
                      <Tag>B</Tag>
                    </PmtInf>
                    <PmtInf>
                      <PmtInfId>PMT-2</PmtInfId>
                    </PmtInf>
                  </CstmrCdtTrfInitn>
                </Document>
                """;

        CanonicalDocument doc = parser.parse(xml);
        assertThat(doc.messageType()).contains(MessageType.PAIN_001);
        assertThat(doc.valuesAt("/Document/CstmrCdtTrfInitn/PmtInf[1]/PmtInfId")).containsExactly("PMT-1");
        assertThat(doc.valuesAt("/Document/CstmrCdtTrfInitn/PmtInf[2]/PmtInfId")).containsExactly("PMT-2");
        assertThat(doc.valuesAt("/Document/CstmrCdtTrfInitn/PmtInf[1]/Tag[1]")).containsExactly("A");
        assertThat(doc.valuesAt("/Document/CstmrCdtTrfInitn/PmtInf[1]/Tag[2]")).containsExactly("B");

        List<CanonicalEntry> pmtIds = doc.entriesWithLocalSuffix("PmtInf/PmtInfId");
        assertThat(pmtIds).extracting(CanonicalEntry::value).containsExactly("PMT-1", "PMT-2");
    }

    @Test
    void suffixMatchingRespectsSegmentBoundaries() {
        String xml = """
                <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08">
                  <FIToFICstmrCdtTrf>
                    <CdtTrfTxInf>
                      <DbtrAgt><FinInstnId><BICFI>DEUTDEFF</BICFI></FinInstnId></DbtrAgt>
                      <CdtrAgt><FinInstnId><BIC>CHASUS33</BIC></FinInstnId></CdtrAgt>
                    </CdtTrfTxInf>
                  </FIToFICstmrCdtTrf>
                </Document>
                """;

        CanonicalDocument doc = parser.parse(xml);
        assertThat(doc.entriesWithLocalSuffix("BIC"))
                .extracting(CanonicalEntry::value)
                .containsExactly("CHASUS33");
        assertThat(doc.entriesWithLocalSuffix("/BICFI"))
                .extracting(CanonicalEntry::value)
                .containsExactly("DEUTDEFF");
        assertThat(doc.entriesWithLocalSuffix("CdtTrfTxInf/CdtrAgt/FinInstnId/BIC"))
                .extracting(CanonicalEntry::value)
                .containsExactly("CHASUS33");
        assertThat(doc.entriesWithLocalSuffix("CdtTrfTxInf[2]/CdtrAgt/FinInstnId/BIC")).isEmpty();
    }

    @Test
    void entriesByPathPreservesOrderAndAttributesStaySorted() {
        CanonicalEntry entry = new CanonicalEntry("/a/b", null, Map.of("z", "1", "a", "2"));
        assertThat(entry.value()).isEmpty();
        assertThat(List.copyOf(entry.attributes().keySet())).containsExactly("a", "z");

        CanonicalDocument doc = new CanonicalDocument(
                null,
                null,
                List.of(
                        new CanonicalEntry("/Root/Item", "first", null),
                        new CanonicalEntry("/Root/Other", "mid", Map.of()),
                        new CanonicalEntry("/Root/Item", "second", Map.of())));
        Map<String, List<CanonicalEntry>> grouped = doc.entriesByPath();
        assertThat(List.copyOf(grouped.keySet())).containsExactly("/Root/Item", "/Root/Other");
        assertThat(grouped.get("/Root/Item")).extracting(CanonicalEntry::value).containsExactly("first", "second");
        assertThat(doc.entriesMatching(p -> p.endsWith("/Other")))
                .extracting(CanonicalEntry::value)
                .containsExactly("mid");
    }
}
