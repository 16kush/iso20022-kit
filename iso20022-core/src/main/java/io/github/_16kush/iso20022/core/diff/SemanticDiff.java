package io.github._16kush.iso20022.core.diff;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.CanonicalEntry;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

public final class SemanticDiff {
    private static final Pattern PLAIN_DECIMAL = Pattern.compile("-?\\d+(\\.\\d+)?");
    private static final Comparator<DiffDelta> DELTA_ORDER = Comparator
        .comparing(DiffDelta::path)
        .thenComparing(delta -> delta.kind().name())
        .thenComparing(DiffDelta::detail);

    private SemanticDiff() {
    }

    public static DiffResult diff(CanonicalDocument expected, CanonicalDocument actual) {
        return diff(expected, actual, VolatilePathConfig.empty(), DiffMode.STRICT_SCALE);
    }

    public static DiffResult diff(
        CanonicalDocument expected,
        CanonicalDocument actual,
        VolatilePathConfig volatileConfig,
        DiffMode mode
    ) {
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(actual, "actual");
        VolatilePathConfig effectiveConfig = volatileConfig == null ? VolatilePathConfig.empty() : volatileConfig;
        DiffMode effectiveMode = mode == null ? DiffMode.STRICT_SCALE : mode;

        Map<String, List<CanonicalEntry>> expectedByPath = expected.entriesByPath();
        Map<String, List<CanonicalEntry>> actualByPath = actual.entriesByPath();

        Set<String> allPaths = new TreeSet<>();
        allPaths.addAll(expectedByPath.keySet());
        allPaths.addAll(actualByPath.keySet());

        List<DiffDelta> deltas = new ArrayList<>();
        Set<String> ignoredPaths = new TreeSet<>();

        for (String path : allPaths) {
            if (effectiveConfig.isVolatile(path)) {
                ignoredPaths.add(path);
                continue;
            }
            List<CanonicalEntry> expEntries = expectedByPath.getOrDefault(path, List.of());
            List<CanonicalEntry> actEntries = actualByPath.getOrDefault(path, List.of());
            int max = Math.max(expEntries.size(), actEntries.size());
            for (int i = 0; i < max; i++) {
                String occurrenceDetail = max > 1 ? "occurrence " + (i + 1) : "";
                if (i >= expEntries.size()) {
                    deltas.add(new DiffDelta(DeltaKind.ADDED, path, null, actEntries.get(i).value(), occurrenceDetail));
                } else if (i >= actEntries.size()) {
                    deltas.add(new DiffDelta(DeltaKind.REMOVED, path, expEntries.get(i).value(), null, occurrenceDetail));
                } else {
                    compareEntry(path, expEntries.get(i), actEntries.get(i), max, i, effectiveMode, deltas);
                }
            }
        }

        deltas.sort(DELTA_ORDER);
        return new DiffResult(deltas, ignoredPaths, effectiveMode);
    }

    private static void compareEntry(
        String path,
        CanonicalEntry expected,
        CanonicalEntry actual,
        int occurrenceCount,
        int occurrenceIndex,
        DiffMode mode,
        List<DiffDelta> deltas
    ) {
        if (!valuesEqual(expected.value(), actual.value(), mode)) {
            String detail = occurrenceCount > 1 ? "occurrence " + (occurrenceIndex + 1) : "";
            deltas.add(new DiffDelta(DeltaKind.CHANGED, path, expected.value(), actual.value(), detail));
        }

        Map<String, String> expAttrs = expected.attributes();
        Map<String, String> actAttrs = actual.attributes();
        if (expAttrs.isEmpty() && actAttrs.isEmpty()) {
            return;
        }
        Set<String> attrNames = new TreeSet<>();
        attrNames.addAll(expAttrs.keySet());
        attrNames.addAll(actAttrs.keySet());
        for (String attrName : attrNames) {
            String expVal = expAttrs.get(attrName);
            String actVal = actAttrs.get(attrName);
            if (!Objects.equals(expVal, actVal)) {
                String detail = occurrenceCount > 1
                    ? "attribute " + attrName + " (occurrence " + (occurrenceIndex + 1) + ")"
                    : "attribute " + attrName;
                deltas.add(new DiffDelta(DeltaKind.ATTRIBUTE_CHANGED, path, expVal, actVal, detail));
            }
        }
    }

    private static boolean valuesEqual(String expected, String actual, DiffMode mode) {
        if (mode == DiffMode.NORMALIZED_SCALE
            && expected != null
            && actual != null
            && PLAIN_DECIMAL.matcher(expected).matches()
            && PLAIN_DECIMAL.matcher(actual).matches()) {
            return new BigDecimal(expected).compareTo(new BigDecimal(actual)) == 0;
        }
        return Objects.equals(expected, actual);
    }
}
