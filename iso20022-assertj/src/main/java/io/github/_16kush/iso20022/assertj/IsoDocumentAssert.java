package io.github._16kush.iso20022.assertj;

import io.github._16kush.iso20022.core.diff.DiffMode;
import io.github._16kush.iso20022.core.diff.DiffResult;
import io.github._16kush.iso20022.core.diff.SemanticDiff;
import io.github._16kush.iso20022.core.diff.VolatilePathConfig;
import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.MessageType;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.rules.RuleEngine;
import io.github._16kush.iso20022.core.rules.Violation;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.assertj.core.api.AbstractAssert;

public final class IsoDocumentAssert extends AbstractAssert<IsoDocumentAssert, CanonicalDocument> {

    private static final HardenedXmlParser PARSER = new HardenedXmlParser();
    private static final RuleEngine RULE_ENGINE = new RuleEngine();
    private static final PiiRedactor REDACTOR = new PiiRedactor();

    private VolatilePathConfig volatileConfig = VolatilePathConfig.empty();
    private DiffMode diffMode = DiffMode.STRICT_SCALE;
    private boolean redactPii;

    public IsoDocumentAssert(CanonicalDocument actual) {
        super(actual, IsoDocumentAssert.class);
    }

    public IsoDocumentAssert ignoringVolatilePaths(String... patterns) {
        Objects.requireNonNull(patterns, "patterns must not be null");
        return ignoringVolatilePaths(Arrays.asList(patterns));
    }

    public IsoDocumentAssert ignoringVolatilePaths(Collection<String> patterns) {
        Objects.requireNonNull(patterns, "patterns must not be null");
        this.volatileConfig = this.volatileConfig.mergedWith(patterns);
        return this;
    }

    public IsoDocumentAssert withVolatileConfig(VolatilePathConfig config) {
        this.volatileConfig = Objects.requireNonNull(config, "config must not be null");
        return this;
    }

    public IsoDocumentAssert withVolatileConfig(Path yamlPath) {
        Objects.requireNonNull(yamlPath, "yamlPath must not be null");
        this.volatileConfig = VolatilePathConfig.fromYaml(yamlPath);
        return this;
    }

    public IsoDocumentAssert withDiffMode(DiffMode mode) {
        this.diffMode = Objects.requireNonNull(mode, "mode must not be null");
        return this;
    }

    public IsoDocumentAssert strictScale() {
        this.diffMode = DiffMode.STRICT_SCALE;
        return this;
    }

    public IsoDocumentAssert normalizedScale() {
        this.diffMode = DiffMode.NORMALIZED_SCALE;
        return this;
    }

    public IsoDocumentAssert redactingPii() {
        this.redactPii = true;
        return this;
    }

    public IsoDocumentAssert isSemanticallyEqualTo(String expectedXml) {
        Objects.requireNonNull(expectedXml, "expectedXml must not be null");
        return isSemanticallyEqualTo(PARSER.parse(expectedXml));
    }

    public IsoDocumentAssert isSemanticallyEqualTo(Path expectedPath) {
        Objects.requireNonNull(expectedPath, "expectedPath must not be null");
        return isSemanticallyEqualTo(PARSER.parse(expectedPath));
    }

    public IsoDocumentAssert isSemanticallyEqualTo(CanonicalDocument expected) {
        isNotNull();
        Objects.requireNonNull(expected, "expected must not be null");
        DiffResult result = SemanticDiff.diff(expected, actual, volatileConfig, diffMode);
        if (!result.isEqual()) {
            failWithMessage(
                    "Expected ISO 20022 documents to be semantically equal (mode=%s), but found %d difference(s):%n%s",
                    result.mode(),
                    result.deltas().size(),
                    result.format(activeRedactor()));
        }
        return this;
    }

    public IsoDocumentAssert hasNoViolations() {
        isNotNull();
        List<Violation> violations = RULE_ENGINE.validate(actual, activeRedactor());
        if (!violations.isEmpty()) {
            failWithMessage(
                    "Expected ISO 20022 document to have no rule violations, but found %d:%n%s",
                    violations.size(),
                    formatViolations(violations));
        }
        return this;
    }

    public IsoDocumentAssert hasViolation(String ruleId) {
        isNotNull();
        Objects.requireNonNull(ruleId, "ruleId must not be null");
        List<Violation> violations = RULE_ENGINE.validate(actual, activeRedactor());
        boolean found = violations.stream().anyMatch(v -> ruleId.equals(v.ruleId()));
        if (!found) {
            String foundSummary = violations.isEmpty()
                    ? "<none>"
                    : violations.stream()
                            .map(Violation::ruleId)
                            .collect(Collectors.joining(", "));
            failWithMessage(
                    "Expected ISO 20022 document to have violation <%s>, but found: %s",
                    ruleId,
                    foundSummary);
        }
        return this;
    }

    public IsoDocumentAssert hasMessageType(MessageType expectedType) {
        isNotNull();
        Objects.requireNonNull(expectedType, "expectedType must not be null");
        MessageType actualType = actual.messageType().orElse(null);
        if (actualType != expectedType) {
            failWithMessage(
                    "Expected ISO 20022 message type <%s>, but was <%s> (namespace: <%s>)",
                    expectedType,
                    actualType == null ? "unsupported" : actualType,
                    actual.namespaceUri());
        }
        return this;
    }

    private PiiRedactor activeRedactor() {
        return redactPii ? REDACTOR : null;
    }

    private static String formatViolations(List<Violation> violations) {
        return violations.stream()
                .map(IsoDocumentAssert::formatViolation)
                .collect(Collectors.joining(System.lineSeparator()));
    }

    private static String formatViolation(Violation violation) {
        StringBuilder sb = new StringBuilder();
        sb.append("  [").append(violation.severity()).append("] ")
                .append(violation.ruleId()).append(' ')
                .append(violation.xpath()).append(": ")
                .append(violation.message());
        if (violation.snippet() != null && !violation.snippet().isBlank()) {
            sb.append(" (snippet: ").append(violation.snippet()).append(')');
        }
        if (violation.specReference() != null && !violation.specReference().isBlank()) {
            sb.append(" [").append(violation.specReference()).append(']');
        }
        return sb.toString();
    }
}
