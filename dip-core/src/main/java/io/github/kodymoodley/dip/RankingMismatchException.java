package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when a saved ranking cannot be used for a knowledge base: it was computed for a
/// different knowledge base, for example because the ontology has changed since the ranking was
/// saved, or it was saved by a version of DIP that writes another version of the format. Rank
/// the knowledge base again with [DefeasibleReasoner#of(KnowledgeBase)] and save the new
/// ranking.
public final class RankingMismatchException extends Exception {

  @Serial private static final long serialVersionUID = 1L;

  RankingMismatchException(String message) {
    super(message);
  }
}
