package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when HermiT, the classical reasoner behind every check, fails on the input, for example
/// on a datatype it does not support. The message says what was being checked. The cause is
/// HermiT's own exception.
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
