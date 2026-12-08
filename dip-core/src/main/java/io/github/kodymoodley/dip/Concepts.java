package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SequencedSet;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectAllValuesFrom;
import org.semanticweb.owlapi.model.OWLObjectComplementOf;
import org.semanticweb.owlapi.model.OWLObjectExactCardinality;
import org.semanticweb.owlapi.model.OWLObjectIntersectionOf;
import org.semanticweb.owlapi.model.OWLObjectMaxCardinality;
import org.semanticweb.owlapi.model.OWLObjectMinCardinality;
import org.semanticweb.owlapi.model.OWLObjectSomeValuesFrom;
import org.semanticweb.owlapi.model.OWLObjectUnionOf;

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

  /// The concept with `owl:Thing` and `owl:Nothing` taken out wherever they make no difference,
  /// at every depth: ⊥ goes from unions and ⊤ from intersections, ¬⊤ becomes ⊥ and ¬⊥ becomes ⊤,
  /// a union with ⊤ becomes ⊤, an intersection with ⊥ becomes ⊥, and so do restrictions whose
  /// filler is ⊤ or ⊥ where that decides them. The result means the same as the concept.
  ///
  /// HermiT 1.4.5.519 crashes on a union whose operands all simplify to ⊥, such as
  /// `owl:Nothing or not owl:Thing`, which the materialisation of a default can produce
  /// (docs/algorithms.md, Section 9). These are the same reductions HermiT makes, so no such
  /// union is left for it.
  static OWLClassExpression simplified(OWLClassExpression concept) {
    return switch (concept) {
      case OWLObjectIntersectionOf i -> {
        List<OWLClassExpression> operands = simplifiedAll(i.getOperandsAsList());
        yield operands.stream().anyMatch(OWLClassExpression::isOWLNothing)
            ? FACTORY.getOWLNothing()
            : and(operands.stream().filter(o -> !o.isOWLThing()).toList());
      }
      case OWLObjectUnionOf u -> {
        List<OWLClassExpression> operands = simplifiedAll(u.getOperandsAsList());
        yield operands.stream().anyMatch(OWLClassExpression::isOWLThing)
            ? FACTORY.getOWLThing()
            : or(operands.stream().filter(o -> !o.isOWLNothing()).toList());
      }
      case OWLObjectComplementOf c -> {
        OWLClassExpression operand = simplified(c.getOperand());
        if (operand.isOWLThing()) {
          yield FACTORY.getOWLNothing();
        }
        yield operand.isOWLNothing() ? FACTORY.getOWLThing() : not(operand);
      }
      case OWLObjectSomeValuesFrom s -> {
        OWLClassExpression filler = simplified(s.getFiller());
        yield filler.isOWLNothing()
            ? FACTORY.getOWLNothing()
            : FACTORY.getOWLObjectSomeValuesFrom(s.getProperty(), filler);
      }
      case OWLObjectAllValuesFrom a -> {
        OWLClassExpression filler = simplified(a.getFiller());
        yield filler.isOWLThing()
            ? FACTORY.getOWLThing()
            : FACTORY.getOWLObjectAllValuesFrom(a.getProperty(), filler);
      }
      case OWLObjectMinCardinality m -> {
        OWLClassExpression filler = simplified(m.getFiller());
        if (m.getCardinality() == 0) {
          yield FACTORY.getOWLThing();
        }
        yield filler.isOWLNothing()
            ? FACTORY.getOWLNothing()
            : FACTORY.getOWLObjectMinCardinality(m.getCardinality(), m.getProperty(), filler);
      }
      case OWLObjectExactCardinality e -> {
        OWLClassExpression filler = simplified(e.getFiller());
        if (filler.isOWLNothing()) {
          yield e.getCardinality() == 0 ? FACTORY.getOWLThing() : FACTORY.getOWLNothing();
        }
        yield FACTORY.getOWLObjectExactCardinality(e.getCardinality(), e.getProperty(), filler);
      }
      case OWLObjectMaxCardinality m -> {
        OWLClassExpression filler = simplified(m.getFiller());
        yield filler.isOWLNothing()
            ? FACTORY.getOWLThing()
            : FACTORY.getOWLObjectMaxCardinality(m.getCardinality(), m.getProperty(), filler);
      }
      // OWLClassExpression is not a sealed type. Classes, nominals, Self restrictions and data
      // restrictions hold no class expression to simplify.
      default -> concept;
    };
  }

  private static List<OWLClassExpression> simplifiedAll(List<OWLClassExpression> concepts) {
    List<OWLClassExpression> result = new ArrayList<>();
    for (OWLClassExpression concept : concepts) {
      result.add(simplified(concept));
    }
    return result;
  }
}
