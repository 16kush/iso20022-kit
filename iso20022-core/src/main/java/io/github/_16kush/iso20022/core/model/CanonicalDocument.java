package io.github._16kush.iso20022.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Immutable, namespace-prefix-independent view of an ISO 20022 XML document.
 */
public final class CanonicalDocument {
    private final MessageType messageType;
    private final String namespaceUri;
    private final List<CanonicalEntry> entries;

    public CanonicalDocument(MessageType messageType, String namespaceUri, List<CanonicalEntry> entries) {
        this.messageType = messageType;
        this.namespaceUri = namespaceUri == null ? "" : namespaceUri;
        this.entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public Optional<MessageType> messageType() {
        return Optional.ofNullable(messageType);
    }

    public String namespaceUri() {
        return namespaceUri;
    }

    public List<CanonicalEntry> entries() {
        return entries;
    }

    public Optional<CanonicalEntry> firstEntry(String path) {
        if (path == null) {
            return Optional.empty();
        }
        for (CanonicalEntry entry : entries) {
            if (path.equals(entry.path())) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    public List<CanonicalEntry> entriesMatching(Predicate<String> pathPredicate) {
        Objects.requireNonNull(pathPredicate, "pathPredicate must not be null");
        List<CanonicalEntry> matches = new ArrayList<>();
        for (CanonicalEntry entry : entries) {
            if (pathPredicate.test(entry.path())) {
                matches.add(entry);
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Returns entries whose trailing path segments match {@code suffix}.
     * Array indices ({@code [n]}) on entry segments are ignored unless the
     * corresponding segment in {@code suffix} specifies an index.
     */
    public List<CanonicalEntry> entriesWithLocalSuffix(String suffix) {
        if (suffix == null || suffix.isEmpty()) {
            return List.of();
        }
        String normalizedSuffix = suffix.startsWith("/") ? suffix.substring(1) : suffix;
        if (normalizedSuffix.isEmpty()) {
            return List.of();
        }
        String[] suffixSegments = normalizedSuffix.split("/", -1);
        List<CanonicalEntry> matches = new ArrayList<>();
        for (CanonicalEntry entry : entries) {
            if (matchesSuffix(entry.path(), suffixSegments)) {
                matches.add(entry);
            }
        }
        return List.copyOf(matches);
    }

    public Map<String, List<CanonicalEntry>> entriesByPath() {
        Map<String, List<CanonicalEntry>> grouped = new LinkedHashMap<>();
        for (CanonicalEntry entry : entries) {
            grouped.computeIfAbsent(entry.path(), ignored -> new ArrayList<>()).add(entry);
        }
        Map<String, List<CanonicalEntry>> immutable = new LinkedHashMap<>(grouped.size());
        for (Map.Entry<String, List<CanonicalEntry>> group : grouped.entrySet()) {
            immutable.put(group.getKey(), Collections.unmodifiableList(group.getValue()));
        }
        return Collections.unmodifiableMap(immutable);
    }

    public List<String> valuesAt(String path) {
        if (path == null) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (CanonicalEntry entry : entries) {
            if (path.equals(entry.path())) {
                values.add(entry.value());
            }
        }
        return List.copyOf(values);
    }

    private static boolean matchesSuffix(String path, String[] suffixSegments) {
        String normalizedPath = path.startsWith("/") ? path.substring(1) : path;
        String[] pathSegments = normalizedPath.split("/", -1);
        if (suffixSegments.length > pathSegments.length) {
            return false;
        }
        int offset = pathSegments.length - suffixSegments.length;
        for (int i = 0; i < suffixSegments.length; i++) {
            String pathSeg = pathSegments[offset + i];
            String suffixSeg = suffixSegments[i];
            if (suffixSeg.indexOf('[') >= 0) {
                if (!pathSeg.equals(suffixSeg)) {
                    return false;
                }
            } else {
                if (!stripIndex(pathSeg).equals(suffixSeg)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String stripIndex(String segment) {
        int bracket = segment.indexOf('[');
        return bracket >= 0 && segment.endsWith("]") ? segment.substring(0, bracket) : segment;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CanonicalDocument that)) {
            return false;
        }
        return messageType == that.messageType
                && namespaceUri.equals(that.namespaceUri)
                && entries.equals(that.entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(messageType, namespaceUri, entries);
    }

    @Override
    public String toString() {
        return "CanonicalDocument[messageType=" + messageType
                + ", namespaceUri=" + namespaceUri
                + ", entries=" + entries.size() + "]";
    }
}
