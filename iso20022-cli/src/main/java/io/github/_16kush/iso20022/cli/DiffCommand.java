package io.github._16kush.iso20022.cli;

import io.github._16kush.iso20022.core.diff.DiffMode;
import io.github._16kush.iso20022.core.diff.DiffResult;
import io.github._16kush.iso20022.core.diff.SemanticDiff;
import io.github._16kush.iso20022.core.diff.VolatilePathConfig;
import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import io.github._16kush.iso20022.core.xml.IsoXmlException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(
        name = "diff",
        mixinStandardHelpOptions = true,
        description = "Semantically diff two ISO 20022 XML payment files.")
public final class DiffCommand implements Callable<Integer> {

    public enum Format {
        TEXT,
        JSON
    }

    static final class ScaleOptions {
        @Option(names = "--strict-scale", description = "Compare raw decimal text including trailing zeros (default).")
        boolean strictScale;

        @Option(
                names = "--normalized-scale",
                description = "Compare numeric decimals by value (ignoring trailing zeros).")
        boolean normalizedScale;
    }

    @Parameters(index = "0", paramLabel = "<expected>", description = "Expected ISO 20022 XML file.")
    private Path expected;

    @Parameters(index = "1", paramLabel = "<actual>", description = "Actual ISO 20022 XML file.")
    private Path actual;

    @Option(
            names = "--format",
            defaultValue = "TEXT",
            description = "Output format: ${COMPLETION-CANDIDATES} (default: ${DEFAULT-VALUE}).")
    private Format format;

    @Option(names = "--volatile-config", description = "YAML file listing volatile path patterns to ignore.")
    private Path volatileConfigPath;

    @Option(
            names = "--ignore",
            paramLabel = "<pattern>",
            description = "Volatile path pattern to ignore (repeatable).")
    private List<String> ignorePatterns = new ArrayList<>();

    @ArgGroup(exclusive = true, multiplicity = "0..1")
    private ScaleOptions scaleOptions = new ScaleOptions();

    @Option(
            names = "--redact-pii",
            description = "Mask IBANs, account identifiers, party names, and postal addresses in output.")
    private boolean redactPii;

    @Spec
    private CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        PiiRedactor redactor = redactPii ? new PiiRedactor() : null;

        VolatilePathConfig volatileConfig;
        try {
            volatileConfig = volatileConfigPath == null
                    ? VolatilePathConfig.empty()
                    : VolatilePathConfig.fromYaml(volatileConfigPath);
            if (ignorePatterns != null && !ignorePatterns.isEmpty()) {
                volatileConfig = volatileConfig.mergedWith(ignorePatterns);
            }
        } catch (RuntimeException ex) {
            err.println("Volatile config error: " + sanitizeError(ex.getMessage(), redactor));
            return Iso20022Cli.EXIT_ERROR;
        }

        DiffMode mode = scaleOptions != null && scaleOptions.normalizedScale
                ? DiffMode.NORMALIZED_SCALE
                : DiffMode.STRICT_SCALE;

        HardenedXmlParser parser = new HardenedXmlParser();
        CanonicalDocument expectedDoc;
        CanonicalDocument actualDoc;
        try {
            expectedDoc = parser.parse(expected);
        } catch (IsoXmlException | UncheckedIOException | IllegalArgumentException ex) {
            err.println(expected + ": " + sanitizeError(ex.getMessage(), redactor));
            return Iso20022Cli.EXIT_ERROR;
        }
        try {
            actualDoc = parser.parse(actual);
        } catch (IsoXmlException | UncheckedIOException | IllegalArgumentException ex) {
            err.println(actual + ": " + sanitizeError(ex.getMessage(), redactor));
            return Iso20022Cli.EXIT_ERROR;
        }

        DiffResult result = SemanticDiff.diff(expectedDoc, actualDoc, volatileConfig, mode);
        out.println(OutputFormatter.formatDiff(format, expected, actual, result, redactor));
        return result.isEqual() ? Iso20022Cli.EXIT_OK : Iso20022Cli.EXIT_VIOLATIONS;
    }

    private static String sanitizeError(String message, PiiRedactor redactor) {
        String text = message == null ? "Unexpected error" : message;
        return redactor == null ? text : redactor.redactXmlText(text);
    }
}
