package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

/// The names of the closures on the command line, such as `basic-relevant`, and in the output,
/// such as `basic relevant`.
///
/// Stateless and safe to use from any thread.
final class ClosureNames implements ITypeConverter<Closure> {

  /// The names that `--closure` accepts.
  private static final String NAMES =
      "preferential, rational, basic-relevant, minimal-relevant or lexicographic";

  /// The description of the `--closure` option, shared by the commands that have it.
  static final String OPTION_DESCRIPTION =
      "Answer only for this closure: "
          + NAMES
          + ". Can be given more than once. Without it, every closure is answered.";

  /// The name of the closure on the command line.
  static String optionName(Closure closure) {
    return switch (closure) {
      case PREFERENTIAL -> "preferential";
      case RATIONAL -> "rational";
      case BASIC_RELEVANT -> "basic-relevant";
      case MINIMAL_RELEVANT -> "minimal-relevant";
      case LEXICOGRAPHIC -> "lexicographic";
    };
  }

  /// The name of the closure in the output.
  static String label(Closure closure) {
    return optionName(closure).replace('-', ' ');
  }

  /// The closures chosen with `--closure`, weakest first, or `all` when none were chosen.
  static Set<Closure> chosen(Collection<Closure> named, Set<Closure> all) {
    return named.isEmpty() ? all : EnumSet.copyOf(named);
  }

  /// The closure with this command-line name, in any capitalisation.
  @Override
  public Closure convert(String value) {
    for (Closure closure : Closure.values()) {
      if (optionName(closure).equalsIgnoreCase(value)) {
        return closure;
      }
    }
    throw new TypeConversionException("'" + value + "' is not a closure; expected " + NAMES);
  }
}
