package io.github.kodymoodley.dip.cli;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

/// Runs a command with a time limit: on a thread of its own, which is interrupted when the time
/// is up. DIP then stops the command after the classical check that is running, with
/// [io.github.kodymoodley.dip.ReasoningInterruptedException].
///
/// A classical check can take long, and is not stopped part way. If the command has not stopped
/// a while after the interrupt, the program stops waiting for it and reports the time limit;
/// [Main#main] then ends the program, and the thread with it.
final class TimeLimit {

  /// How long to wait for the command to stop after it is interrupted.
  private static final Duration GRACE = Duration.ofSeconds(10);

  private TimeLimit() {}

  /// What running the command gave: its exit status, or what it threw.
  private record Outcome(int status, @Nullable Throwable thrown) {}

  /// The exit status of the command, run with the time limit, or [Main#TIME_LIMIT_REACHED] if it
  /// did not stop in time. Whatever the command throws is thrown here, as if it had run on this
  /// thread.
  ///
  /// @throws InterruptedException if this thread is interrupted while it waits
  static int run(Duration limit, Callable<Integer> command) throws InterruptedException {
    AtomicReference<@Nullable Outcome> outcome = new AtomicReference<>();
    Thread worker =
        Thread.ofPlatform()
            .name("dip-command")
            // The program can end while the command is still in a classical check.
            .daemon(true)
            .unstarted(() -> outcome.set(runCatching(command)));
    worker.start();
    if (!worker.join(limit)) {
      worker.interrupt();
      if (!worker.join(GRACE)) {
        return Main.TIME_LIMIT_REACHED;
      }
    }
    Outcome finished = outcome.get();
    if (finished == null) {
      throw new IllegalStateException("The command thread ended without an outcome");
    }
    Throwable thrown = finished.thrown();
    return switch (thrown) {
      case null -> finished.status();
      case RuntimeException e -> throw e;
      case Error e -> throw e;
      default -> throw new IllegalStateException("The command failed", thrown);
    };
  }

  private static Outcome runCatching(Callable<Integer> command) {
    try {
      return new Outcome(command.call(), null);
    } catch (Throwable thrown) {
      // Every failure, Errors included, goes back to the waiting thread, which throws it.
      return new Outcome(0, thrown);
    }
  }
}
