package io.github._16kush.iso20022.core.model;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Single leaf element extracted into canonical path/value/attribute form.
 * Text values are kept verbatim (no numeric parsing) to preserve decimal scale.
 */
public record CanonicalEntry(String path, String value, Map<String, String> attributes) {
    public CanonicalEntry {
        Objects.requireNonNull(path, "path must not be null");
        value = value == null ? "" : value;
        if (attributes == null || attributes.isEmpty()) {
            attributes = Collections.emptyMap();
        } else {
            TreeMap<String, String> sorted = new TreeMap<>();
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                String key = Objects.requireNonNull(entry.getKey(), "attribute name must not be null");
                sorted.put(key, entry.getValue() == null ? "" : entry.getValue());
            }
            attributes = Collections.unmodifiableMap(sorted);
        }
    }
}
