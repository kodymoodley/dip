package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDisjointClassesAxiom;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/// A default `antecedent ⊑~ consequent`: a typical instance of the antecedent is an instance of
/// the consequent.
///
/// Two defaults are equal when their class expressions are equal. Instances are immutable and
/// safe to share between threads.
///
/// @param antecedent the class whose typical instances the default describes
/// @param consequent what a typical instance of the antecedent is
public record Default(OWLClassExpression antecedent, OWLClassExpression consequent) {

  /// Makes the default `antecedent ⊑~ consequent`.
  ///
  /// @throws NullPointerException if either class expression is null
  public Default {
    Objects.requireNonNull(antecedent, "antecedent");
    Objects.requireNonNull(consequent, "consequent");
  }

  /// The default that a defeasible `DisjointClasses(first second)` gives:
  /// `first ⊔ second ⊑~ ¬(first ⊓ second)` (docs/algorithms.md, Section 2; Moodley's thesis,
  /// Lemma 23). It holds when no typical instance of either class is in both.
  ///
  /// @param first one class
  /// @param second the other class
  /// @return the default
  /// @throws NullPointerException if an argument is null
  public static Default forDisjointClasses(OWLClassExpression first, OWLClassExpression second) {
    List<OWLClassExpression> pair = List.of(first, second);
    return new Default(Concepts.or(pair), Concepts.not(Concepts.and(pair)));
  }

  /// The default that a defeasible `EquivalentClasses(C1 … Cn)` gives:
  /// `C1 ⊔ … ⊔ Cn ⊑~ C1 ⊓ … ⊓ Cn` (docs/algorithms.md, Section 2). It holds when the typical
  /// instances of every class are the same.
  ///
  /// One class is allowed, because OWLAPI keeps each class of an `EquivalentClasses` axiom once,
  /// so `EquivalentClasses(C C)` has the one class C. It gives `C ⊑~ C`, which always holds.
  ///
  /// @param classes the classes, at least one
  /// @return the default
  /// @throws NullPointerException if `classes` or a class is null
  /// @throws IllegalArgumentException if there are no classes
  public static Default forEquivalentClasses(List<? extends OWLClassExpression> classes) {
    List<OWLClassExpression> operands = List.copyOf(classes);
    if (operands.isEmpty()) {
      throw new IllegalArgumentException("Equivalence needs at least one class");
    }
    return new Default(Concepts.or(operands), Concepts.and(operands));
  }

  /// The defaults that a class axiom gives when it is defeasible (docs/algorithms.md,
  /// Section 2): one for `SubClassOf` and for `EquivalentClasses`, and one for each pair of
  /// classes for `DisjointClasses`. The axiom's annotations play no part.
  ///
  /// @return the defaults, or nothing for an axiom of any other type
  static Optional<List<Default>> forClassAxiom(OWLAxiom axiom) {
    return switch (axiom) {
      case OWLSubClassOfAxiom s ->
          Optional.of(List.of(new Default(s.getSubClass(), s.getSuperClass())));
      case OWLDisjointClassesAxiom d -> Optional.of(forDisjointClasses(d.getOperandsAsList()));
      case OWLEquivalentClassesAxiom e ->
          Optional.of(List.of(forEquivalentClasses(e.getOperandsAsList())));
      default -> Optional.empty();
    };
  }

  /// The defaults that a defeasible `DisjointClasses(C1 … Cn)` gives: one for each pair of the
  /// classes, as [#forDisjointClasses(OWLClassExpression, OWLClassExpression)] makes it, each pair
  /// once, in the order of the list (docs/algorithms.md, Section 2).
  ///
  /// @param classes the classes
  /// @return the defaults; none when there are fewer than two classes
  /// @throws NullPointerException if `classes` or a class is null
  public static List<Default> forDisjointClasses(List<? extends OWLClassExpression> classes) {
    List<Default> pairs = new ArrayList<>();
    for (int i = 0; i < classes.size(); i++) {
      for (int j = i + 1; j < classes.size(); j++) {
        pairs.add(forDisjointClasses(classes.get(i), classes.get(j)));
      }
    }
    return List.copyOf(pairs);
  }

  /// The materialisation `¬antecedent ⊔ consequent` (docs/algorithms.md, Section 1).
  OWLClassExpression materialisation() {
    return Concepts.or(List.of(Concepts.not(antecedent), consequent));
  }

  /// The conjunction of the materialisations of the defaults, ⊓S̄ in docs/algorithms.md. It is
  /// `owl:Thing` when there are no defaults (TOCL Definition 25).
  static OWLClassExpression conjunctionOfMaterialisations(Collection<Default> defaults) {
    return Concepts.and(defaults.stream().map(Default::materialisation).toList());
  }

  /// The strict axiom `antecedent ⊑ consequent`. The ranking adds it to the strict part when the
  /// default has infinite rank (docs/algorithms.md, Section 4).
  OWLSubClassOfAxiom asSubClassOf() {
    return Concepts.factory().getOWLSubClassOfAxiom(antecedent, consequent);
  }
}
