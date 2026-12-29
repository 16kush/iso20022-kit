package io.github._16kush.iso20022.core.diff;

import java.util.Objects;

public record DiffDelta(
    DeltaKind kind,
    String path,
    String expectedValue,
    String actualValue,
    String detail
) {
    public DiffDelta {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(path, "path");
        detail = detail == null ? "" : detail;
    }
}
