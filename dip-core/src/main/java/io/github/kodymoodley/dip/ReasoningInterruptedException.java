package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when the thread that asks a question is interrupted, for example because a program
/// cancelled a task that was taking too long. DIP checks before each classical check, so the
/// question stops soon after the interrupt. The thread's interrupt status stays set.
public final class ReasoningInterruptedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  ReasoningInterruptedException(String message) {
    super(message);
  }

  ReasoningInterruptedException(String message, Throwable cause) {
    super(message, cause);
  }
}
