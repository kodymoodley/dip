package io.github.kodymoodley.dip;

import java.io.Serial;

/// Thrown when a saved ranking was computed for a different knowledge base, for example because
/// the ontology has changed since the ranking was saved. Rank the knowledge base again with
/// [DefeasibleReasoner#of(KnowledgeBase)] and save the new ranking.
public final class RankingMismatchException extends Exception {

  @Serial private static final long serialVersionUID = 1L;

  RankingMismatchException(String message) {
    super(message);
  }
}
