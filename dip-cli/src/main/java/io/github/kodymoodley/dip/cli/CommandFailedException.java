package io.github.kodymoodley.dip.cli;

import java.io.Serial;

/// Thrown when a command cannot answer for a reason the user can act on, such as a class
/// expression with an unknown name or an inconsistent ontology. `dip` prints only the message.
/// Any other unexpected exception is a bug, and `dip` prints its stack trace.
final class CommandFailedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  CommandFailedException(String message) {
    super(message);
  }

  CommandFailedException(String message, Throwable cause) {
    super(message, cause);
  }
}
