package io.github._16kush.iso20022.core.xml;

/**
 * Thrown when XML parsing, security hardening, schema resolution, or schema verification fails.
 */
public final class IsoXmlException extends RuntimeException {
    public IsoXmlException(String message) {
        super(message);
    }

    public IsoXmlException(String message, Throwable cause) {
        super(message, cause);
    }
}
