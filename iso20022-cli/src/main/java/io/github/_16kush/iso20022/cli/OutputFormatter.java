package io.github._16kush.iso20022.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github._16kush.iso20022.core.diff.DiffDelta;
import io.github._16kush.iso20022.core.diff.DiffResult;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.rules.RuleMetadata;
import io.github._16kush.iso20022.core.rules.Severity;
import io.github._16kush.iso20022.core.rules.Violation;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OutputFormatter {

    private static final String SARIF_SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json";
    private static final String SARIF_VERSION = "2.1.0";

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public record FileValidationResult(Path file, List<Violation> violations) {
        public FileValidationResult {
            violations = List.copyOf(violations);
        }
    }

    private OutputFormatter() {
    }

    public static String formatValidation(
            ValidateCommand.Format format,
            List<FileValidationResult> results,
            List<RuleMetadata> rules) {
        return switch (format) {
            case TEXT -> formatValidationText(results);
            case JSON -> formatValidationJson(results);
            case SARIF -> formatValidationSarif(results, rules);
        };
    }

    public static String formatDiff(
            DiffCommand.Format format,
            Path expected,
            Path actual,
            DiffResult result,
            PiiRedactor redactor) {
        return switch (format) {
            case TEXT -> formatDiffText(result, redactor);
            case JSON -> formatDiffJson(expected, actual, result, redactor);
        };
    }

    private static String formatValidationText(List<FileValidationResult> results) {
        int totalViolations = results.stream().mapToInt(r -> r.violations().size()).sum();
        if (totalViolations == 0) {
            return "OK: " + results.size() + " file(s) valid, 0 violations.";
        }

        StringBuilder sb = new StringBuilder();
        int failedFiles = 0;
        for (FileValidationResult fileResult : results) {
            if (fileResult.violations().isEmpty()) {
                continue;
            }
            failedFiles++;
            sb.append(fileResult.file())
                    .append(": ")
                    .append(fileResult.violations().size())
                    .append(" violation(s)")
                    .append(System.lineSeparator());
            for (Violation violation : fileResult.violations()) {
                sb.append("  [").append(violation.severity()).append("] ")
                        .append(violation.ruleId()).append(' ')
                        .append(violation.xpath()).append(": ")
                        .append(violation.message());
                if (violation.snippet() != null && !violation.snippet().isBlank()) {
                    sb.append(" | snippet: ").append(violation.snippet());
                }
                if (violation.specReference() != null && !violation.specReference().isBlank()) {
                    sb.append(" (").append(violation.specReference()).append(')');
                }
                sb.append(System.lineSeparator());
            }
        }
        sb.append("FAIL: ")
                .append(totalViolations)
                .append(" violation(s) across ")
                .append(failedFiles)
                .append(" of ")
                .append(results.size())
                .append(" file(s).");
        return sb.toString();
    }

    private static String formatValidationJson(List<FileValidationResult> results) {
        int totalViolations = results.stream().mapToInt(r -> r.violations().size()).sum();
        List<Map<String, Object>> fileEntries = new ArrayList<>();
        for (FileValidationResult fileResult : results) {
            List<Map<String, Object>> violationEntries = new ArrayList<>();
            for (Violation violation : fileResult.violations()) {
                Map<String, Object> v = new LinkedHashMap<>();
                v.put("ruleId", violation.ruleId());
                v.put("severity", violation.severity().name());
                v.put("xpath", violation.xpath());
                v.put("message", violation.message());
                v.put("snippet", violation.snippet());
                v.put("specReference", violation.specReference());
                violationEntries.add(v);
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("file", normalizeUri(fileResult.file()));
            entry.put("violationCount", fileResult.violations().size());
            entry.put("violations", violationEntries);
            fileEntries.add(entry);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("tool", Iso20022Cli.TOOL_NAME);
        root.put("version", Iso20022Cli.TOOL_VERSION);
        root.put("totalFiles", results.size());
        root.put("totalViolations", totalViolations);
        root.put("files", fileEntries);
        return writeJson(root);
    }

    private static String formatValidationSarif(
            List<FileValidationResult> results,
            List<RuleMetadata> rules) {
        List<Map<String, Object>> ruleEntries = new ArrayList<>();
        for (RuleMetadata rule : rules) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", rule.id());
            entry.put("name", rule.title());
            entry.put("shortDescription", Map.of("text", rule.title()));
            entry.put("fullDescription", Map.of("text", rule.description()));
            entry.put("defaultConfiguration", Map.of("level", toSarifLevel(rule.severity())));
            entry.put("properties", Map.of("specReference", nonNull(rule.specReference())));
            ruleEntries.add(entry);
        }

        List<Map<String, Object>> sarifResults = new ArrayList<>();
        for (FileValidationResult fileResult : results) {
            String uri = normalizeUri(fileResult.file());
            for (Violation violation : fileResult.violations()) {
                Map<String, Object> physicalLocation = new LinkedHashMap<>();
                physicalLocation.put("artifactLocation", Map.of("uri", uri));

                Map<String, Object> logicalLocation = new LinkedHashMap<>();
                logicalLocation.put("fullyQualifiedName", nonNull(violation.xpath()));
                logicalLocation.put("kind", "element");

                Map<String, Object> location = new LinkedHashMap<>();
                location.put("physicalLocation", physicalLocation);
                location.put("logicalLocations", List.of(logicalLocation));

                Map<String, Object> properties = new LinkedHashMap<>();
                properties.put("snippet", nonNull(violation.snippet()));
                properties.put("specReference", nonNull(violation.specReference()));

                Map<String, Object> sarifResult = new LinkedHashMap<>();
                sarifResult.put("ruleId", violation.ruleId());
                sarifResult.put("level", toSarifLevel(violation.severity()));
                sarifResult.put("message", Map.of("text", nonNull(violation.message())));
                sarifResult.put("locations", List.of(location));
                sarifResult.put("properties", properties);
                sarifResults.add(sarifResult);
            }
        }

        Map<String, Object> driver = new LinkedHashMap<>();
        driver.put("name", Iso20022Cli.TOOL_NAME);
        driver.put("version", Iso20022Cli.TOOL_VERSION);
        driver.put("informationUri", Iso20022Cli.INFO_URI);
        driver.put("rules", ruleEntries);

        Map<String, Object> run = new LinkedHashMap<>();
        run.put("tool", Map.of("driver", driver));
        run.put("results", sarifResults);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("$schema", SARIF_SCHEMA);
        root.put("version", SARIF_VERSION);
        root.put("runs", List.of(run));
        return writeJson(root);
    }

    private static String formatDiffText(DiffResult result, PiiRedactor redactor) {
        if (result.isEqual()) {
            return "EQUAL (mode=" + result.mode()
                    + ", ignoredPaths=" + result.ignoredPaths().size() + ")";
        }
        return "DIFF (mode=" + result.mode()
                + ", deltas=" + result.deltas().size()
                + ", ignoredPaths=" + result.ignoredPaths().size() + ")"
                + System.lineSeparator()
                + result.format(redactor);
    }

    private static String formatDiffJson(
            Path expected,
            Path actual,
            DiffResult result,
            PiiRedactor redactor) {
        List<Map<String, Object>> deltaEntries = new ArrayList<>();
        for (DiffDelta delta : result.deltas()) {
            String expectedVal = delta.expectedValue();
            String actualVal = delta.actualValue();
            if (redactor != null) {
                expectedVal = expectedVal == null ? null : redactor.redactValue(delta.path(), expectedVal);
                actualVal = actualVal == null ? null : redactor.redactValue(delta.path(), actualVal);
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("kind", delta.kind().name());
            entry.put("path", delta.path());
            entry.put("expectedValue", expectedVal);
            entry.put("actualValue", actualVal);
            entry.put("detail", nonNull(delta.detail()));
            deltaEntries.add(entry);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("equal", result.isEqual());
        root.put("mode", result.mode().name());
        root.put("expected", normalizeUri(expected));
        root.put("actual", normalizeUri(actual));
        root.put("ignoredPaths", new ArrayList<>(result.ignoredPaths()));
        root.put("deltaCount", result.deltas().size());
        root.put("deltas", deltaEntries);
        return writeJson(root);
    }

    private static String toSarifLevel(Severity severity) {
        return severity == Severity.ERROR ? "error" : "warning";
    }

    private static String normalizeUri(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    private static String writeJson(Object payload) {
        try {
            return JSON_MAPPER.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new UncheckedIOException("Failed to serialize JSON output", ex);
        }
    }
}
