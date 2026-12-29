package io.github._16kush.iso20022.core.rules;

import java.util.Objects;

public record RuleMetadata(
        String id,
        Severity severity,
        String title,
        String specReference,
        String description) {

    public RuleMetadata {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(severity, "severity must not be null");
        title = title == null ? "" : title;
        specReference = specReference == null ? "" : specReference;
        description = description == null ? "" : description;
    }
}
