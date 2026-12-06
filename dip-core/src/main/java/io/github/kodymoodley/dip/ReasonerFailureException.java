package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when the classical reasoner behind every check fails on the input, for example on a
/// malformed literal. The message names the reasoner and says what was being checked. The cause
/// is the reasoner's own exception.
///
/// This is not a sign of an inconsistent knowledge base: inconsistency is reported as a result,
/// not as an exception.
public final class ReasonerFailureException extends RuntimeException {

  @Serial
  private static final long serialVersionUID = 1L;

  ReasonerFailureException(String message, Throwable cause) {
    super(message, cause);
  }
}
