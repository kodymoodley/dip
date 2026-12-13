package io.github.kodymoodley.dip.cli;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

/// Reads a length of time from the command line: a positive whole number followed by `ms`, `s`,
/// `m` or `h`, such as `30s`, or an ISO-8601 duration such as `PT1M30S`.
final class Durations implements ITypeConverter<Duration> {

  private static final Pattern SIMPLE = Pattern.compile("(\\d+)(ms|s|m|h)");

  @Override
  public Duration convert(String text) {
    Matcher simple = SIMPLE.matcher(text.strip().toLowerCase(Locale.ROOT));
    Duration duration;
    if (simple.matches()) {
      long amount = Long.parseLong(simple.group(1));
      duration =
          switch (simple.group(2)) {
            case "ms" -> Duration.ofMillis(amount);
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default ->
                throw new IllegalStateException("The pattern has no unit " + simple.group(2));
          };
    } else {
      try {
        duration = Duration.parse(text.strip());
      } catch (DateTimeParseException e) {
        throw new TypeConversionException(
            "'" + text + "' is not a length of time such as 30s, 5m or 1h");
      }
    }
    if (duration.isNegative() || duration.isZero()) {
      throw new TypeConversionException("A time limit must be longer than zero: '" + text + "'");
    }
    return duration;
  }
}
