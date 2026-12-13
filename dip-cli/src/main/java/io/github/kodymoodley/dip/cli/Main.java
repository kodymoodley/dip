package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.ReasonerFailureException;
import io.github.kodymoodley.dip.ReasoningInterruptedException;
import java.io.Console;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Duration;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.util.VersionInfo;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Help.Ansi;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParseResult;
import picocli.CommandLine.Spec;
import picocli.CommandLine.UnmatchedArgumentException;

/// The `dip` command: defeasible reasoning on an ontology file.
///
/// Exit status: 0 when the question was answered, whether the answer is yes or no; 1 when it
/// could not be answered, for example because a file cannot be read or the ontology is
/// inconsistent; 2 when the command line is wrong; 3 when the time limit of `--timeout` was
/// reached; 70 when DIP failed unexpectedly, which is a bug.
@Command(
    name = "dip",
    mixinStandardHelpOptions = true,
    // Gives every command its own --help and --version.
    scope = CommandLine.ScopeType.INHERIT,
    versionProvider = Main.Version.class,
    description = "Defeasible reasoning for OWL ontologies.",
    exitCodeListHeading = "%nExit status:%n",
    exitCodeList = {
      " 0:The question was answered, yes or no.",
      " 1:It could not be answered, for example because a file cannot be read or the ontology is"
          + " inconsistent.",
      " 2:The command line is wrong.",
      " 3:The time limit of --timeout was reached.",
      "70:DIP failed unexpectedly. This is a bug; --debug shows the details."
    },
    subcommands = {
      RankCommand.class,
      EntailsCommand.class,
      InstanceCommand.class,
      CommandLine.HelpCommand.class
    })
public final class Main implements Runnable {

  /// The exit status when a question could not be answered.
  static final int NOT_ANSWERED = 1;

  /// The exit status when the time limit of `--timeout` was reached.
  static final int TIME_LIMIT_REACHED = 3;

  /// The exit status when DIP failed unexpectedly (`EX_SOFTWARE` in BSD's sysexits).
  static final int INTERNAL_ERROR = 70;

  @Spec private CommandSpec spec;

  private Main() {}

  /// Runs the command and exits with its status. A failure to write the output, for example to
  /// a full disk, also gives exit status 1.
  ///
  /// @param args the command line
  public static void main(String[] args) {
    System.exit(run(args, new UnixLinesWriter(System.out), new UnixLinesWriter(System.err)));
  }

  /// Runs the command with the given output and error writers, and returns its exit status.
  static int run(String[] args, PrintWriter out, PrintWriter err) {
    int status = commandLine().setOut(out).setErr(err).execute(args);
    // A PrintWriter never throws when it cannot write; it only remembers that it failed.
    if (out.checkError()) {
      err.println("dip: cannot write the output");
      return status == 0 ? NOT_ANSWERED : status;
    }
    return status;
  }

  /// The command line of `dip`, ready to run.
  // System.console() can still be null when no console is available at all, as in Maven's
  // test process, although Error Prone's SystemConsoleNull check says it no longer is.
  @SuppressWarnings("SystemConsoleNull")
  static CommandLine commandLine() {
    var commandLine =
        new CommandLine(new Main())
            .setExecutionStrategy(Main::execute)
            .setExecutionExceptionHandler(Main::report)
            .setParameterExceptionHandler(Main::reportUsage);
    // Every command takes --timeout and --debug. Only this class reads them, so they are added
    // here rather than as a field in each command.
    for (CommandLine command : commandLine.getSubcommands().values()) {
      if (!(command.getCommand() instanceof CommandLine.HelpCommand)) {
        command.addMixin("run", new RunOptions());
      }
    }
    // Colours only on a terminal: picocli's own check lets them into redirected help on some
    // Windows terminals.
    Console console = System.console();
    boolean terminal = console != null && console.isTerminal();
    commandLine.setColorScheme(
        CommandLine.Help.defaultColorScheme(terminal ? Ansi.AUTO : Ansi.OFF));
    return commandLine;
  }

  /// Without a command, says which commands there are.
  @Override
  public void run() {
    throw new ParameterException(
        spec.commandLine(), "Missing a command: rank, entails or instance");
  }

  /// Runs the command that was asked for, with its time limit if it has one. A stack overflow or
  /// a lack of memory is reported in one line, with how to give Java more.
  private static int execute(ParseResult parseResult) {
    ParseResult command = innermost(parseResult);
    CommandLine commandLine = command.commandSpec().commandLine();
    Duration limit = runOptions(command).timeout();
    try {
      return limit == null
          ? runCatchingErrors(parseResult, commandLine)
          : TimeLimit.run(limit, () -> runCatchingErrors(parseResult, commandLine));
    } catch (InterruptedException e) {
      // Nothing interrupts this thread; if something did, the command is stopped like one
      // that ran out of time.
      Thread.currentThread().interrupt();
      commandLine.getErr().println("dip: stopped, because the program was interrupted");
      return TIME_LIMIT_REACHED;
    }
  }

  private static int runCatchingErrors(ParseResult parseResult, CommandLine commandLine) {
    try {
      return new CommandLine.RunLast().execute(parseResult);
    } catch (StackOverflowError e) {
      commandLine
          .getErr()
          .println(
              "dip: the ontology or the question is nested too deeply to read. Give Java a"
                  + " larger stack, for example: java -Xss64m -jar dip.jar ...");
      return NOT_ANSWERED;
    } catch (OutOfMemoryError e) {
      commandLine
          .getErr()
          .println("dip: out of memory. Give Java more, for example: java -Xmx8g -jar dip.jar ...");
      return NOT_ANSWERED;
    }
  }

  /// Prints why a command could not answer and returns its exit status. This is the one place
  /// where every exception is caught: the top of the program.
  private static int report(Exception e, CommandLine commandLine, ParseResult parseResult) {
    PrintWriter err = commandLine.getErr();
    return switch (e) {
      case ReasoningInterruptedException _ -> {
        err.println("dip: stopped, because the time limit was reached");
        yield TIME_LIMIT_REACHED;
      }
      case IOException _, CommandFailedException _, ReasonerFailureException _ -> {
        err.println("dip: " + e.getMessage());
        yield NOT_ANSWERED;
      }
      default -> {
        if (runOptions(innermost(parseResult)).debug()) {
          e.printStackTrace(err);
        } else {
          err.println(
              "dip: unexpected failure: "
                  + e
                  + ". This is a bug in DIP. Run the command again with --debug to see the"
                  + " details, and report them.");
        }
        yield INTERNAL_ERROR;
      }
    };
  }

  /// Prints what is wrong with the command line in one line, with a pointer to the help, and
  /// returns exit status 2.
  private static int reportUsage(ParameterException e, String[] args) {
    CommandLine commandLine = e.getCommandLine();
    PrintWriter err = commandLine.getErr();
    err.println("dip: " + e.getMessage());
    UnmatchedArgumentException.printSuggestions(e, err);
    err.println(
        "Run '" + commandLine.getCommandSpec().qualifiedName() + " --help' to see how to use it.");
    return commandLine.getCommandSpec().exitCodeOnInvalidInput();
  }

  /// The run options of the command, or the defaults for `dip` itself, which has none.
  private static RunOptions runOptions(ParseResult command) {
    CommandSpec mixin = command.commandSpec().mixins().get("run");
    return mixin != null && mixin.userObject() instanceof RunOptions options
        ? options
        : new RunOptions();
  }

  /// The parse result of the command that runs: the last subcommand.
  private static ParseResult innermost(ParseResult parseResult) {
    ParseResult current = parseResult;
    while (current.hasSubcommand()) {
      current = current.subcommand();
    }
    return current;
  }

  /// The version from the jar's manifest, with the versions of the libraries that answers
  /// depend on, for bug reports.
  static final class Version implements IVersionProvider {

    @Override
    public String[] getVersion() {
      String version = Main.class.getPackage().getImplementationVersion();
      return new String[] {
        "dip " + (version == null ? "(development build)" : version),
        "OWLAPI " + VersionInfo.getVersionInfo().getVersion(),
        "HermiT " + hermitVersion(),
        "Java " + Runtime.version() + " (" + System.getProperty("java.vendor") + ")"
      };
    }

    /// HermiT gives its version only through a reasoner, so one is made for an empty ontology.
    private static String hermitVersion() {
      try {
        OWLReasoner reasoner =
            new ReasonerFactory()
                .createReasoner(OWLManager.createOWLOntologyManager().createOntology());
        try {
          var v = reasoner.getReasonerVersion();
          return v.getMajor() + "." + v.getMinor() + "." + v.getPatch() + "." + v.getBuild();
        } finally {
          reasoner.dispose();
        }
      } catch (OWLOntologyCreationException e) {
        return "(unknown: " + e.getMessage() + ")";
      }
    }
  }
}
