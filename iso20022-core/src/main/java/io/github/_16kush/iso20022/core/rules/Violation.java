package io.github._16kush.iso20022.core.rules;

import io.github._16kush.iso20022.core.redact.PiiRedactor;
import java.util.Objects;

public record Violation(
        String ruleId,
        Severity severity,
        String xpath,
        String message,
        String snippet,
        String specReference) {

    public Violation {
        Objects.requireNonNull(ruleId, "ruleId must not be null");
        Objects.requireNonNull(severity, "severity must not be null");
        xpath = xpath == null ? "" : xpath;
        message = message == null ? "" : message;
        snippet = snippet == null ? "" : snippet;
        specReference = specReference == null ? "" : specReference;
    }

    public Violation redacted(PiiRedactor redactor) {
        Objects.requireNonNull(redactor, "redactor must not be null");
        return new Violation(
                ruleId,
                severity,
                xpath,
                redactor.redactXmlText(message),
                redactor.redactSnippet(xpath, snippet),
                specReference);
    }
}
