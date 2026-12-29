package io.github._16kush.iso20022.cli;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import io.github._16kush.iso20022.core.model.MessageType;
import io.github._16kush.iso20022.core.redact.PiiRedactor;
import io.github._16kush.iso20022.core.rules.RuleEngine;
import io.github._16kush.iso20022.core.rules.RuleMetadata;
import io.github._16kush.iso20022.core.rules.Severity;
import io.github._16kush.iso20022.core.rules.Violation;
import io.github._16kush.iso20022.core.xml.HardenedXmlParser;
import io.github._16kush.iso20022.core.xml.IsoXmlException;
import io.github._16kush.iso20022.core.xml.XsdValidator;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(
        name = "validate",
        mixinStandardHelpOptions = true,
        description = "Validate one or more ISO 20022 XML files against public invariant rules and optional XSDs.")
public final class ValidateCommand implements Callable<Integer> {

    public enum Format {
        TEXT,
        JSON,
        SARIF
    }

    private static final RuleMetadata XSD_RULE_METADATA = new RuleMetadata(
            "ISO-XSD-001",
            Severity.ERROR,
            "XSD schema validation",
            "User-supplied XSD",
            "Validates message structure against user-supplied ISO 20022 XSD schemas.");

    @Parameters(paramLabel = "<files>", arity = "1..*", description = "ISO 20022 XML files to validate.")
    private List<Path> files;

    @Option(
            names = "--format",
            defaultValue = "TEXT",
            description = "Output format: ${COMPLETION-CANDIDATES} (default: ${DEFAULT-VALUE}).")
    private Format format;

    @Option(names = "--xsd-dir", description = "Directory containing user-supplied ISO 20022 XSD files.")
    private Path xsdDir;

    @Option(names = "--xsd-manifest", description = "SHA-256 manifest file pinning allowed XSD files.")
    private Path xsdManifest;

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

        if (xsdManifest != null && xsdDir == null) {
            err.println("--xsd-manifest requires --xsd-dir.");
            return Iso20022Cli.EXIT_ERROR;
        }

        XsdValidator xsdValidator = null;
        if (xsdDir != null) {
            try {
                Map<String, String> pins = xsdManifest == null
                        ? Map.of()
                        : XsdValidator.loadSha256Manifest(xsdManifest);
                xsdValidator = new XsdValidator(xsdDir, pins);
            } catch (RuntimeException ex) {
                err.println("XSD setup error: " + sanitizeError(ex.getMessage(), redactor));
                return Iso20022Cli.EXIT_ERROR;
            }
        }

        HardenedXmlParser parser = new HardenedXmlParser();
        RuleEngine engine = new RuleEngine();
        List<OutputFormatter.FileValidationResult> results = new ArrayList<>();
        boolean hasViolations = false;

        for (Path file : files) {
            try {
                CanonicalDocument document = parser.parse(file);
                List<Violation> violations = new ArrayList<>(engine.validate(document, redactor));
                if (xsdValidator != null && document.messageType().isPresent()) {
                    MessageType messageType = document.messageType().get();
                    for (XsdValidator.XsdValidationError xsdError : xsdValidator.validate(file, messageType)) {
                        Violation violation = RuleEngine.fromXsdError(xsdError);
                        violations.add(redactor == null ? violation : violation.redacted(redactor));
                    }
                }
                if (!violations.isEmpty()) {
                    hasViolations = true;
                }
                results.add(new OutputFormatter.FileValidationResult(file, violations));
            } catch (IsoXmlException | UncheckedIOException | IllegalArgumentException ex) {
                err.println(file + ": " + sanitizeError(ex.getMessage(), redactor));
                return Iso20022Cli.EXIT_ERROR;
            }
        }

        List<RuleMetadata> rules = new ArrayList<>(engine.ruleMetadata());
        if (xsdValidator != null) {
            rules.add(XSD_RULE_METADATA);
        }

        out.println(OutputFormatter.formatValidation(format, results, rules));
        return hasViolations ? Iso20022Cli.EXIT_VIOLATIONS : Iso20022Cli.EXIT_OK;
    }

    private static String sanitizeError(String message, PiiRedactor redactor) {
        String text = message == null ? "Unexpected error" : message;
        return redactor == null ? text : redactor.redactXmlText(text);
    }
}
