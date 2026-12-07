package io.github.kodymoodley.dip;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import org.semanticweb.owlapi.model.OWLClassExpression;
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
  /// @param classes the classes, at least two
  /// @return the default
  /// @throws NullPointerException if `classes` or a class is null
  /// @throws IllegalArgumentException if there are fewer than two classes
  public static Default forEquivalentClasses(List<? extends OWLClassExpression> classes) {
    List<OWLClassExpression> operands = List.copyOf(classes);
    if (operands.size() < 2) {
      throw new IllegalArgumentException("Equivalence needs at least two classes: " + operands);
    }
    return new Default(Concepts.or(operands), Concepts.and(operands));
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
