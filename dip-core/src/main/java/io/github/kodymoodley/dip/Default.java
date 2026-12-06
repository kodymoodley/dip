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
