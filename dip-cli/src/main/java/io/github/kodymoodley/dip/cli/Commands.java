package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.DefeasibleReasoner;

/// What the question commands share.
final class Commands {

  private Commands() {}

  /// Stops with a clear message when the ontology is inconsistent, since every question would
  /// then hold.
  ///
  /// @throws IllegalStateException if the knowledge base of the reasoner is inconsistent
  static void requireConsistent(DefeasibleReasoner reasoner) {
    if (!reasoner.isConsistent()) {
      throw new IllegalStateException(
          "The ontology is inconsistent, so every question would hold."
              + " Run 'dip rank' on it to see its ranking.");
    }
  }
}
