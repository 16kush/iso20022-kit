package io.github._16kush.iso20022.assertj;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import java.nio.file.Path;

public final class Iso20022Assertions {

    private static final HardenedXmlParser PARSER = new HardenedXmlParser();

    private Iso20022Assertions() {
    }

    public static IsoDocumentAssert assertThatIso(String xml) {
        return new IsoDocumentAssert(xml == null ? null : PARSER.parse(xml));
    }

    public static IsoDocumentAssert assertThatIso(Path xmlPath) {
        return new IsoDocumentAssert(xmlPath == null ? null : PARSER.parse(xmlPath));
    }

    public static IsoDocumentAssert assertThatIso(CanonicalDocument document) {
        return new IsoDocumentAssert(document);
    }
}
