package fr.ils.ikeyplus.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.File;

@Command(name="ikeyplus")
public class CommandLineInterface {

    @Parameters(index = "0", description = "sdd input file")
    private File inputSdd;


    public static void main(String... args) {
        final int exitCode = new CommandLine(new CommandLineInterface()).execute(args);
        System.exit(exitCode);
    }
}
