package io.github.kodymoodley.dip;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.SequencedSet;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;

/// Builds class expressions.
///
/// Intersections and unions are never built with fewer than two distinct operands. OWLAPI 5
/// rejects an empty one, and a one-operand intersection is not valid OWL 2 and is not equal to
/// its operand (docs/algorithms.md, Section 9).
///
/// Stateless and safe to use from any thread.
final class Concepts {

  private static final OWLDataFactory FACTORY = OWLManager.getOWLDataFactory();

  private Concepts() {}

  /// The data factory the library uses to build OWL objects. Objects from any OWLAPI data
  /// factory can be mixed freely.
  static OWLDataFactory factory() {
    return FACTORY;
  }

  /// The intersection of the operands: `owl:Thing` for none, the operand itself for one.
  static OWLClassExpression and(Collection<? extends OWLClassExpression> operands) {
    SequencedSet<OWLClassExpression> distinct = new LinkedHashSet<>(operands);
    return switch (distinct.size()) {
      case 0 -> FACTORY.getOWLThing();
      case 1 -> distinct.getFirst();
      default -> FACTORY.getOWLObjectIntersectionOf(distinct);
    };
  }

  /// The union of the operands: `owl:Nothing` for none, the operand itself for one.
  static OWLClassExpression or(Collection<? extends OWLClassExpression> operands) {
    SequencedSet<OWLClassExpression> distinct = new LinkedHashSet<>(operands);
    return switch (distinct.size()) {
      case 0 -> FACTORY.getOWLNothing();
      case 1 -> distinct.getFirst();
      default -> FACTORY.getOWLObjectUnionOf(distinct);
    };
  }

  /// The complement of the concept.
  static OWLClassExpression not(OWLClassExpression concept) {
    return FACTORY.getOWLObjectComplementOf(concept);
  }
}
