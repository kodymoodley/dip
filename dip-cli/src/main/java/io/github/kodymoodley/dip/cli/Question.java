package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Default;
import java.util.ArrayList;
import java.util.List;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// A question that `dip entails` answers, written as one axiom the way Protégé writes it: a
/// question about classes, or about one individual.
sealed interface Question {

  /// A question about classes: `C SubClassOf D`, `C EquivalentTo D` or `C DisjointWith D`, or
  /// one of the lists `EquivalentClasses: C1, …, Cn` and `DisjointClasses: C1, …, Cn`.
  ///
  /// @param relation how the question relates the classes
  /// @param classes the classes, two for `SubClassOf` and at least two otherwise
  record Classes(Relation relation, List<OWLClassExpression> classes) implements Question {

    /// @throws IllegalArgumentException if there are too few or, for `SubClassOf`, too many
    ///     classes
    public Classes {
      classes = List.copyOf(classes);
      boolean rightNumber =
          relation == Relation.SUB_CLASS_OF ? classes.size() == 2 : classes.size() >= 2;
      if (!rightNumber) {
        throw new IllegalArgumentException(relation + " with " + classes.size() + " classes");
      }
    }

    /// The defaults the question asks about. They come out the same way as from defeasible
    /// axioms (docs/algorithms.md, Section 2): one default for `SubClassOf` and for
    /// equivalence, and one for each pair of classes for disjointness. The answer is yes when
    /// every one of them follows.
    List<Default> asDefaults() {
      return switch (relation) {
        case SUB_CLASS_OF -> List.of(new Default(classes.getFirst(), classes.getLast()));
        case EQUIVALENT -> List.of(Default.forEquivalentClasses(classes));
        case DISJOINT -> {
          List<Default> pairs = new ArrayList<>();
          for (int i = 0; i < classes.size(); i++) {
            for (int j = i + 1; j < classes.size(); j++) {
              pairs.add(Default.forDisjointClasses(classes.get(i), classes.get(j)));
            }
          }
          yield pairs;
        }
      };
    }
  }

  /// A question about one individual: whether it is an instance of a class.
  ///
  /// @param asked the question as asked: a class assertion `a Type C`, or a role assertion
  ///     `a r b`
  /// @param individual the individual asked about
  /// @param concept the class: `C`, or `r value b` for a role assertion, which means the same
  record Instance(OWLAxiom asked, OWLNamedIndividual individual, OWLClassExpression concept)
      implements Question {}

  /// How a question about classes relates them.
  enum Relation {
    SUB_CLASS_OF,
    EQUIVALENT,
    DISJOINT
  }
}
