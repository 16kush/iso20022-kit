package io.github._16kush.iso20022.core.model;

import java.util.Optional;

/**
 * Supported ISO 20022 payment message families and their namespace URI prefixes.
 */
public enum MessageType {
    PACS_008("pacs.008", "urn:iso:std:iso:20022:tech:xsd:pacs.008."),
    PACS_009("pacs.009", "urn:iso:std:iso:20022:tech:xsd:pacs.009."),
    PAIN_001("pain.001", "urn:iso:std:iso:20022:tech:xsd:pain.001.");

    private final String code;
    private final String namespacePrefix;

    MessageType(String code, String namespacePrefix) {
        this.code = code;
        this.namespacePrefix = namespacePrefix;
    }

    public String code() {
        return code;
    }

    public String namespacePrefix() {
        return namespacePrefix;
    }

    public static Optional<MessageType> fromNamespace(String namespaceUri) {
        if (namespaceUri == null || namespaceUri.isEmpty()) {
            return Optional.empty();
        }
        for (MessageType type : values()) {
            if (namespaceUri.startsWith(type.namespacePrefix)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
