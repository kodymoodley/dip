package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import picocli.CommandLine;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;

/// The `--closure` option of the question commands. picocli sets the field when it reads the
/// command line.
final class ClosureOptions {

  @Option(
      names = {"-c", "--closure"},
      paramLabel = "CLOSURE",
      converter = ClosureNames.class,
      description =
          "Answer only for this closure: "
              + ClosureNames.NAMES
              + ". Can be given more than once. Without it, every closure is answered; for a"
              + " question about an individual, every closure but preferential closure, which"
              + " has no procedure for individuals.")
  private List<Closure> named = new ArrayList<>();

  /// The closures named with `--closure`, weakest first, or every closure when none were named.
  Set<Closure> chosen() {
    return named.isEmpty() ? EnumSet.allOf(Closure.class) : EnumSet.copyOf(named);
  }

  /// The closures for a question about an individual: those named with `--closure`, or every
  /// closure that answers such questions when none were named.
  ///
  /// @throws ParameterException if a named closure has no procedure for individuals
  Set<Closure> chosenForIndividuals(CommandLine commandLine) {
    Set<Closure> chosen = EnumSet.noneOf(Closure.class);
    for (Closure closure : chosen()) {
      if (closure.appliesToIndividuals()) {
        chosen.add(closure);
      } else if (!named.isEmpty()) {
        throw new ParameterException(
            commandLine,
            "The "
                + ClosureNames.label(closure)
                + " closure has no procedure for questions about individuals;"
                + " choose another closure");
      }
    }
    return chosen;
  }
}
