package io.github.kodymoodley.dip.reference;

import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.expression.ShortFormEntityChecker;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.util.BidirectionalShortFormProviderAdapter;
import org.semanticweb.owlapi.util.SimpleShortFormProvider;
import org.semanticweb.owlapi.util.mansyntax.ManchesterOWLSyntaxParser;

/// Parses the Manchester syntax used in the expected answers of a test case, against the short
/// names of that case's ontology (test-cases/README.md).
///
/// Public so that the tests of the library can read the test cases the same way as
/// [CaseRunner]. Not thread-safe: the underlying OWLAPI parser keeps state between calls.
public final class ManchesterParser {

  private final ManchesterOWLSyntaxParser parser = OWLManager.createManchesterParser();
  private final OWLOntology ontology;

  /// A parser for the short names of the classes, properties and individuals in `ontology`,
  /// plus `Thing` and `Nothing`.
  public ManchesterParser(OWLOntology ontology) {
    this.ontology = ontology;
    OWLDataFactory df = dataFactory();
    var shortForms =
        new BidirectionalShortFormProviderAdapter(Set.of(ontology), new SimpleShortFormProvider());
    shortForms.add(df.getOWLThing());
    shortForms.add(df.getOWLNothing());
    parser.setOWLEntityChecker(new ShortFormEntityChecker(shortForms));
    parser.setDefaultOntology(ontology);
  }

  /// The data factory of the ontology's manager.
  public OWLDataFactory dataFactory() {
    return ontology.getOWLOntologyManager().getOWLDataFactory();
  }

  /// A class expression such as `Bird and not Flies`.
  public OWLClassExpression concept(String text) {
    parser.setStringToParse(text);
    return parser.parseClassExpression();
  }

  /// An axiom written `C SubClassOf D`. Both sides are parsed as class expressions because the
  /// Manchester axiom parser rejects a left-hand side that starts with `not`.
  public OWLSubClassOfAxiom subClassAxiom(String text) {
    String[] sides = text.split(" SubClassOf ");
    return dataFactory().getOWLSubClassOfAxiom(concept(sides[0]), concept(sides[1]));
  }

  /// The individual of the ontology with this short name.
  ///
  /// @throws IllegalArgumentException if the ontology has no such individual
  public OWLNamedIndividual individual(String name) {
    return ontology
        .individualsInSignature()
        .filter(i -> i.getIRI().getRemainder().orElse("").equals(name))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown individual " + name));
  }
}
