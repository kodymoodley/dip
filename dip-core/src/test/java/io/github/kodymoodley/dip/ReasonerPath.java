package io.github.kodymoodley.dip;

import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// The two ways DIP checks questions about individuals: with a reasoner that supports nominals,
/// on a reasoner kept for the assertions, or without, loading a reasoner for each check
/// (docs/algorithms.md, Section 8). Tests about individuals run on both.
enum ReasonerPath {
  WITH_NOMINALS,
  WITHOUT_NOMINALS;

  /// A reasoner for the knowledge base that takes this path.
  DefeasibleReasoner reasonerFor(KnowledgeBase knowledgeBase) {
    OWLReasonerFactory factory =
        switch (this) {
          case WITH_NOMINALS -> new ReasonerFactory();
          case WITHOUT_NOMINALS -> new HermitWithoutNominals();
        };
    return DefeasibleReasoner.builder(knowledgeBase).classicalReasoner(factory).build();
  }
}
