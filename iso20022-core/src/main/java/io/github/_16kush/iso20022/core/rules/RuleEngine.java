package io.github._16kush.iso20022.core.rules;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.xml.XsdValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class RuleEngine {

    private final List<IsoRule> rules;

    public RuleEngine() {
        this(PublicRules.all());
    }

    public RuleEngine(List<IsoRule> rules) {
        this.rules = List.copyOf(Objects.requireNonNull(rules, "rules must not be null"));
    }

    public List<RuleMetadata> ruleMetadata() {
        return rules.stream().map(IsoRule::metadata).toList();
    }

    public List<Violation> validate(CanonicalDocument document) {
        return validate(document, null);
    }

    public List<Violation> validate(CanonicalDocument document, PiiRedactor redactor) {
        Objects.requireNonNull(document, "document must not be null");
        List<Violation> violations = new ArrayList<>();
        for (IsoRule rule : rules) {
            for (Violation violation : rule.evaluate(document)) {
                violations.add(redactor != null ? violation.redacted(redactor) : violation);
            }
        }
        return List.copyOf(violations);
    }

    public static Violation fromXsdError(XsdValidator.XsdValidationError err) {
        Objects.requireNonNull(err, "err must not be null");
        return new Violation(
                err.ruleId(),
                Severity.ERROR,
                "line:" + err.line() + ":col:" + err.column(),
                err.message(),
                "",
                "User-supplied XSD");
    }
}
