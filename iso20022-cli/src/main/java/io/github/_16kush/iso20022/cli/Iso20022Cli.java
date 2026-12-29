package io.github._16kush.iso20022.cli;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

@Command(
        name = Iso20022Cli.TOOL_NAME,
        mixinStandardHelpOptions = true,
        version = Iso20022Cli.TOOL_VERSION,
        description = "Validate and semantically diff ISO 20022 XML payments (pacs.008, pacs.009, pain.001).",
        subcommands = {ValidateCommand.class, DiffCommand.class})
public final class Iso20022Cli implements Callable<Integer> {

    public static final String TOOL_NAME = "iso20022-kit";
    public static final String TOOL_VERSION = "0.1.0";
    public static final String INFO_URI = "https://github.com/16kush/iso20022-kit";

    public static final int EXIT_OK = 0;
    public static final int EXIT_ERROR = 1;
    public static final int EXIT_VIOLATIONS = 2;

    @Spec
    private CommandSpec spec;

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return EXIT_ERROR;
    }

    public static int execute(PrintWriter out, PrintWriter err, String... args) {
        CommandLine commandLine = new CommandLine(new Iso20022Cli());
        commandLine.setOut(out);
        commandLine.setErr(err);
        commandLine.setCaseInsensitiveEnumValuesAllowed(true);
        commandLine.setParameterExceptionHandler((ex, cliArgs) -> {
            PrintWriter errorWriter = ex.getCommandLine().getErr();
            errorWriter.println(ex.getMessage());
            ex.getCommandLine().usage(errorWriter);
            errorWriter.flush();
            return EXIT_ERROR;
        });
        int exitCode = commandLine.execute(args);
        out.flush();
        err.flush();
        return exitCode;
    }

    public static void main(String[] args) {
        PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        PrintWriter err = new PrintWriter(System.err, true, StandardCharsets.UTF_8);
        int exitCode = execute(out, err, args);
        System.exit(exitCode);
    }
}
