package io.github.kodymoodley.dip.cli;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Option;

/// How a command runs, which every command takes. picocli sets the fields when it reads the
/// command line; [Main] reads them from the parse result before the command runs.
final class RunOptions {

  @Option(
      names = "--timeout",
      paramLabel = "TIME",
      converter = Durations.class,
      description =
          "Stop when the command has run this long, for example 30s, 5m or 1h, with exit status"
              + " 3. A classical check that is running is finished first, which can take a while.")
  private @Nullable Duration timeout;

  @Option(
      names = "--debug",
      description = "When DIP fails unexpectedly, print the full details for a bug report.")
  private boolean debug;

  /// The time limit, if one was given.
  @Nullable Duration timeout() {
    return timeout;
  }

  /// Whether the details of an unexpected failure are wanted.
  boolean debug() {
    return debug;
  }
}
