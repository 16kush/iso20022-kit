package io.github._16kush.iso20022.core.diff;

import io.github._16kush.iso20022.core.redact.PiiRedactor;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public final class DiffResult {
    private final List<DiffDelta> deltas;
    private final Set<String> ignoredPaths;
    private final DiffMode mode;

    public DiffResult(List<DiffDelta> deltas, Set<String> ignoredPaths, DiffMode mode) {
        this.deltas = deltas == null ? List.of() : List.copyOf(deltas);
        this.ignoredPaths = ignoredPaths == null
            ? Set.of()
            : Collections.unmodifiableSortedSet(new TreeSet<>(ignoredPaths));
        this.mode = Objects.requireNonNull(mode, "mode");
    }

    public boolean isEqual() {
        return deltas.isEmpty();
    }

    public List<DiffDelta> deltas() {
        return deltas;
    }

    public Set<String> ignoredPaths() {
        return ignoredPaths;
    }

    public DiffMode mode() {
        return mode;
    }

    public String format(PiiRedactor redactor) {
        StringBuilder sb = new StringBuilder();
        sb.append("Diff mode: ").append(mode)
            .append(" | deltas: ").append(deltas.size())
            .append(" | ignored: ").append(ignoredPaths.size());
        if (!ignoredPaths.isEmpty()) {
            sb.append('\n').append("Ignored paths: ").append(String.join(", ", ignoredPaths));
        }
        if (deltas.isEmpty()) {
            sb.append('\n').append("No differences found.");
            return sb.toString();
        }
        for (DiffDelta delta : deltas) {
            sb.append('\n').append(delta.kind()).append(' ').append(delta.path());
            if (!delta.detail().isEmpty()) {
                sb.append(" [").append(delta.detail()).append(']');
            }
            sb.append(": expected=")
                .append(displayValue(delta.path(), delta.expectedValue(), redactor))
                .append(", actual=")
                .append(displayValue(delta.path(), delta.actualValue(), redactor));
        }
        return sb.toString();
    }

    private static String displayValue(String path, String value, PiiRedactor redactor) {
        if (value == null) {
            return "<absent>";
        }
        return redactor == null ? value : redactor.redactValue(path, value);
    }
}
