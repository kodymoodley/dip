package io.github.kodymoodley.dip;

import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.StringDocumentSource;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/// Short ways to write OWL objects in tests. Every name is in the namespace `urn:test#`, which
/// [#ontology] binds to the empty prefix.
final class Owl {

  static final String NAMESPACE = "urn:test#";
  static final OWLDataFactory DF = OWLManager.getOWLDataFactory();
  static final OWLClass THING = DF.getOWLThing();
  static final OWLClass NOTHING = DF.getOWLNothing();

  private static final String PREFIXES =
      """
      Prefix(:=<%s>)
      Prefix(owl:=<http://www.w3.org/2002/07/owl#>)
      Prefix(rdfs:=<http://www.w3.org/2000/01/rdf-schema#>)
      Prefix(xsd:=<http://www.w3.org/2001/XMLSchema#>)
      Prefix(dip:=<http://cair.org.za/>)
      """
          .formatted(NAMESPACE);

  private Owl() {}

  static OWLClass cls(String name) {
    return DF.getOWLClass(IRI.create(NAMESPACE + name));
  }

  static OWLObjectProperty property(String name) {
    return DF.getOWLObjectProperty(IRI.create(NAMESPACE + name));
  }

  static OWLDataProperty dataProperty(String name) {
    return DF.getOWLDataProperty(IRI.create(NAMESPACE + name));
  }

  static OWLNamedIndividual individual(String name) {
    return DF.getOWLNamedIndividual(IRI.create(NAMESPACE + name));
  }

  /// The default `name ⊑~ nameTypical`, for tests where only the identity of a default matters.
  static Default defaultNamed(String name) {
    return new Default(cls(name), cls(name + "Typical"));
  }

  static OWLSubClassOfAxiom sub(OWLClassExpression sub, OWLClassExpression sup) {
    return DF.getOWLSubClassOfAxiom(sub, sup);
  }

  static OWLClassExpression and(OWLClassExpression... operands) {
    return DF.getOWLObjectIntersectionOf(operands);
  }

  static OWLClassExpression or(OWLClassExpression... operands) {
    return DF.getOWLObjectUnionOf(operands);
  }

  static OWLClassExpression not(OWLClassExpression operand) {
    return DF.getOWLObjectComplementOf(operand);
  }

  static OWLClassExpression some(OWLObjectProperty property, OWLClassExpression filler) {
    return DF.getOWLObjectSomeValuesFrom(property, filler);
  }

  /// Parses the axioms, written in OWL functional syntax, as the ontology `urn:test`.
  static OWLOntology ontology(String axioms) {
    return ontology(OWLManager.createOWLOntologyManager(), "urn:test", axioms);
  }

  /// Parses the axioms, written in OWL functional syntax, as an ontology with the given name in
  /// the given manager. Imports of ontologies already in the manager are resolved there.
  static OWLOntology ontology(OWLOntologyManager manager, String name, String axioms) {
    String document = PREFIXES + "Ontology(<" + name + ">\n" + axioms + "\n)";
    try {
      return manager.loadOntologyFromOntologyDocument(new StringDocumentSource(document));
    } catch (OWLOntologyCreationException e) {
      throw new IllegalArgumentException("Test ontology does not parse: " + document, e);
    }
  }
}
