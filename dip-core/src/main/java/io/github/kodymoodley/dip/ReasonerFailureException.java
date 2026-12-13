package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when the classical reasoner fails on the input, for example on a malformed literal or a
/// datatype facet it does not support. The message names the reasoner and says what it was
/// doing. The cause is the reasoner's own exception.
///
/// This is not a sign of an inconsistent knowledge base: inconsistency is reported as a result,
/// not as an exception.
public final class ReasonerFailureException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  ReasonerFailureException(String message, Throwable cause) {
    super(message, cause);
  }
}
