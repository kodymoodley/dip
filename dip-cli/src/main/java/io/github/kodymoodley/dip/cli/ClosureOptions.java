package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import picocli.CommandLine.Option;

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
              + ". Can be given more than once. Without it, every closure is answered; for"
              + " instance, every closure but preferential closure, which has no procedure for"
              + " individuals.")
  private List<Closure> named = new ArrayList<>();

  /// Whether the closure was named with `--closure`.
  boolean named(Closure closure) {
    return named.contains(closure);
  }

  /// The closures named with `--closure`, weakest first, or `all` when none were named.
  Set<Closure> chosen(Set<Closure> all) {
    return named.isEmpty() ? all : EnumSet.copyOf(named);
  }
}
