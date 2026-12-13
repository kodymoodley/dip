package io.github.kodymoodley.dip;

import java.io.IOException;
import java.io.Serial;

/// Thrown when a file or ontology is not a saved ranking in the format DIP writes
/// (docs/ranking-format.md), for example because an annotation is missing or the ranks were
/// changed by hand. Unlike [RankingMismatchException], ranking the knowledge base again and
/// saving over the file may destroy something that is not a saved ranking, so leave the file
/// alone.
public final class MalformedRankingException extends IOException {

  @Serial private static final long serialVersionUID = 1L;

  MalformedRankingException(String message) {
    super(message);
  }

  MalformedRankingException(String message, Throwable cause) {
    super(message, cause);
  }
}
