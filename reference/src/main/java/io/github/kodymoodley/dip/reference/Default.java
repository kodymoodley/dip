package io.github.kodymoodley.dip.reference;

import java.util.Objects;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/// A defeasible subsumption `antecedent |~ consequent`.
record Default(OWLClassExpression antecedent, OWLClassExpression consequent) {

  Default {
    Objects.requireNonNull(antecedent);
    Objects.requireNonNull(consequent);
  }

  /// The materialisation `not antecedent or consequent`.
  OWLClassExpression materialisation(OWLDataFactory df) {
    return df.getOWLObjectUnionOf(df.getOWLObjectComplementOf(antecedent), consequent);
  }

  /// The classical counterpart `antecedent SubClassOf consequent`.
  OWLSubClassOfAxiom asSubClassOf(OWLDataFactory df) {
    return df.getOWLSubClassOfAxiom(antecedent, consequent);
  }
}
