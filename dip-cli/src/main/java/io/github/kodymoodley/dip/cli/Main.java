package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.ReasonerFailureException;
import java.io.IOException;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParseResult;
import picocli.CommandLine.Spec;

/// The `dip` command: defeasible reasoning on an ontology file.
///
/// Exit status: 0 when the question was answered, whether the answer is yes or no; 1 when it
/// could not be answered, for example because a file cannot be read or the ontology is
/// inconsistent; 2 when the command line is wrong.
@Command(
    name = "dip",
    mixinStandardHelpOptions = true,
    versionProvider = Main.Version.class,
    description = "Defeasible reasoning for OWL ontologies.",
    subcommands = {
      RankCommand.class,
      EntailsCommand.class,
      InstanceCommand.class,
      CommandLine.HelpCommand.class
    })
public final class Main implements Runnable {

  @Spec private CommandSpec spec;

  private Main() {}

  /// Runs the command and exits with its status.
  ///
  /// @param args the command line
  public static void main(String[] args) {
    System.exit(commandLine().execute(args));
  }

  /// The command line of `dip`, ready to run.
  static CommandLine commandLine() {
    return new CommandLine(new Main()).setExecutionExceptionHandler(Main::report);
  }

  /// Without a command, says which commands there are.
  @Override
  public void run() {
    throw new ParameterException(
        spec.commandLine(), "Missing a command: rank, entails or instance");
  }

  /// Prints why a command could not answer, and returns exit status 1. This is the one place
  /// where every exception is caught: the top of the program.
  private static int report(Exception e, CommandLine commandLine, ParseResult parseResult) {
    switch (e) {
      case IOException _,
          IllegalArgumentException _,
          IllegalStateException _,
          ReasonerFailureException _ ->
          commandLine.getErr().println("dip: " + e.getMessage());
      default -> e.printStackTrace(commandLine.getErr());
    }
    return 1;
  }

  /// The version from the jar's manifest.
  static final class Version implements IVersionProvider {

    @Override
    public String[] getVersion() {
      String version = Main.class.getPackage().getImplementationVersion();
      return new String[] {"dip " + (version == null ? "(development build)" : version)};
    }
  }
}
