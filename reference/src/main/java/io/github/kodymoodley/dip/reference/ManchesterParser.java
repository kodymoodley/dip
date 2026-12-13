package io.github.kodymoodley.dip.reference;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.expression.ShortFormEntityChecker;
import org.semanticweb.owlapi.model.OWLAxiom;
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
  /// plus `Thing`, `Nothing`, `topObjectProperty` and `topDataProperty`.
  public ManchesterParser(OWLOntology ontology) {
    this.ontology = ontology;
    OWLDataFactory df = dataFactory();
    var shortForms =
        new BidirectionalShortFormProviderAdapter(Set.of(ontology), new SimpleShortFormProvider());
    shortForms.add(df.getOWLThing());
    shortForms.add(df.getOWLNothing());
    shortForms.add(df.getOWLTopObjectProperty());
    shortForms.add(df.getOWLTopDataProperty());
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

  /// A query of a test case: `C |~ D` for a default, or `C SubClassOf D` for a strict
  /// subsumption.
  ///
  /// @param defeasible whether the query is a default
  /// @param sub the left side
  /// @param sup the right side
  public record Query(boolean defeasible, OWLClassExpression sub, OWLClassExpression sup) {}

  /// Parses a query written `C |~ D` or `C SubClassOf D`.
  ///
  /// @throws IllegalArgumentException if the text has neither form
  public Query query(String text) {
    boolean defeasible = text.contains("|~");
    String[] sides = sides(text, defeasible ? "|~" : " SubClassOf ");
    return new Query(defeasible, concept(sides[0]), concept(sides[1]));
  }

  /// An axiom written `C SubClassOf D`. Both sides are parsed as class expressions because the
  /// Manchester axiom parser rejects a left-hand side that starts with `not`.
  ///
  /// @throws IllegalArgumentException if the text is not of that form
  public OWLSubClassOfAxiom subClassAxiom(String text) {
    String[] sides = sides(text, " SubClassOf ");
    return dataFactory().getOWLSubClassOfAxiom(concept(sides[0]), concept(sides[1]));
  }

  /// The axioms in a JSON array of texts written `C SubClassOf D`.
  ///
  /// @throws IllegalArgumentException if a text is not of that form
  public Set<OWLAxiom> subClassAxioms(JsonNode texts) {
    Set<OWLAxiom> result = new HashSet<>();
    for (JsonNode text : texts) {
      result.add(subClassAxiom(text.asText()));
    }
    return result;
  }

  /// The two sides of `text` around `separator`, without surrounding spaces.
  private static String[] sides(String text, String separator) {
    int at = text.indexOf(separator);
    if (at < 0) {
      throw new IllegalArgumentException("Expected 'C" + separator + "D': " + text);
    }
    return new String[] {
      text.substring(0, at).strip(), text.substring(at + separator.length()).strip()
    };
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
