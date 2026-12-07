package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Default;
import java.io.StringWriter;
import java.io.Writer;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.expression.ShortFormEntityChecker;
import org.semanticweb.owlapi.io.OWLParserException;
import org.semanticweb.owlapi.manchestersyntax.renderer.ManchesterOWLSyntaxObjectRenderer;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObject;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.util.BidirectionalShortFormProviderAdapter;
import org.semanticweb.owlapi.util.SimpleShortFormProvider;
import org.semanticweb.owlapi.util.mansyntax.ManchesterOWLSyntaxParser;

/// Reads and writes class expressions in the Manchester syntax that Protégé uses, with the short
/// names of the entities of one ontology and its imports, such as `Bird and not Flies`.
///
/// Not thread-safe: the OWLAPI parser keeps state between calls.
final class ManchesterSyntax {

  /// A question about two classes: `SubClassOf`, `EquivalentTo` or `DisjointWith` between two
  /// class expressions, as Protégé writes these axioms. The keyword can be written in any
  /// capitalisation.
  private static final Pattern RELATION =
      Pattern.compile("\\s+(SubClassOf|EquivalentTo|DisjointWith)\\s+", Pattern.CASE_INSENSITIVE);

  private final ManchesterOWLSyntaxParser parser = OWLManager.createManchesterParser();
  private final BidirectionalShortFormProviderAdapter shortForms;

  /// Syntax for the short names of the entities in the ontology and its imports, and for
  /// `Thing` and `Nothing`.
  ManchesterSyntax(OWLOntology ontology) {
    OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
    shortForms =
        new BidirectionalShortFormProviderAdapter(
            ontology.importsClosure().toList(), new SimpleShortFormProvider());
    shortForms.add(df.getOWLThing());
    shortForms.add(df.getOWLNothing());
    parser.setOWLEntityChecker(new ShortFormEntityChecker(shortForms));
    parser.setDefaultOntology(ontology);
  }

  /// The two classes of a question and how it relates them.
  ///
  /// @param left the class on the left of the keyword
  /// @param relation the keyword
  /// @param right the class on the right of the keyword
  record ClassQuestion(OWLClassExpression left, Relation relation, OWLClassExpression right) {

    /// The default that the question asks about. Equivalence and disjointness become defaults
    /// the same way as defeasible `EquivalentClasses` and `DisjointClasses` axioms
    /// (docs/algorithms.md, Section 2).
    Default asDefault() {
      return switch (relation) {
        case SUB_CLASS_OF -> new Default(left, right);
        case EQUIVALENT_TO -> Default.forEquivalentClasses(List.of(left, right));
        case DISJOINT_WITH -> Default.forDisjointClasses(left, right);
      };
    }
  }

  /// How a question relates its two classes, with the keyword Protégé writes for it.
  enum Relation {
    SUB_CLASS_OF("SubClassOf"),
    EQUIVALENT_TO("EquivalentTo"),
    DISJOINT_WITH("DisjointWith");

    private final String keyword;

    Relation(String keyword) {
      this.keyword = keyword;
    }

    String keyword() {
      return keyword;
    }

    static Relation fromKeyword(String text) {
      for (Relation relation : values()) {
        if (relation.keyword.equalsIgnoreCase(text)) {
          return relation;
        }
      }
      throw new IllegalArgumentException("Unknown keyword " + text);
    }
  }

  /// A class expression such as `Bird and not Flies`.
  ///
  /// @throws IllegalArgumentException if the text is not a class expression over the names of
  ///     the ontology
  OWLClassExpression classExpression(String text) {
    parser.setStringToParse(text);
    try {
      return parser.parseClassExpression();
    } catch (OWLParserException e) {
      throw new IllegalArgumentException(
          "Cannot read the class expression '"
              + text
              + "': "
              + whereItFailed(Objects.requireNonNullElse(e.getMessage(), "no details")),
          e);
    }
  }

  /// A question such as `Penguin SubClassOf not Flies`, `A EquivalentTo B` or
  /// `A DisjointWith B`.
  ///
  /// @throws IllegalArgumentException if the text is not of one of these forms
  ClassQuestion classQuestion(String text) {
    Matcher matcher = RELATION.matcher(text);
    if (!matcher.find()) {
      throw new IllegalArgumentException(
          "Expected a question such as 'Penguin SubClassOf not Flies', with SubClassOf,"
              + " EquivalentTo or DisjointWith between two classes: "
              + text);
    }
    var relation = Relation.fromKeyword(matcher.group(1));
    OWLClassExpression left = classExpression(text.substring(0, matcher.start()).strip());
    OWLClassExpression right = classExpression(text.substring(matcher.end()).strip());
    return new ClassQuestion(left, relation, right);
  }

  /// The individual of the ontology with this short name.
  ///
  /// @throws IllegalArgumentException if the ontology has no individual with this name
  OWLNamedIndividual individual(String name) {
    return shortForms.getEntities(name).stream()
        .filter(OWLEntity::isOWLNamedIndividual)
        .map(OWLEntity::asOWLNamedIndividual)
        .findFirst()
        .orElseThrow(
            () -> new IllegalArgumentException("The ontology has no individual named " + name));
  }

  /// The object in Manchester syntax with short names, on one line, such as `not (Flies)`.
  String render(OWLObject object) {
    var text = new StringWriter();
    object.accept(new OneLineRenderer(text));
    return text.toString();
  }

  /// OWLAPI's Manchester syntax renderer, which breaks long expressions over several lines
  /// unless told not to. Only a subclass can tell it, because the setting is protected.
  private static final class OneLineRenderer extends ManchesterOWLSyntaxObjectRenderer {

    OneLineRenderer(Writer writer) {
      super(writer, new SimpleShortFormProvider());
      setUseWrapping(false);
    }
  }

  /// The default written `C SubClassOf D`.
  String render(Default d) {
    return render(d.antecedent()) + " SubClassOf " + render(d.consequent());
  }

  /// The question as written, with the keyword in Protégé's capitalisation.
  String render(ClassQuestion question) {
    return render(question.left())
        + " "
        + question.relation().keyword()
        + " "
        + render(question.right());
  }

  /// Where OWLAPI's parser failed, such as `Encountered Flyer at line 1 column 13.`, without the
  /// list of everything it expected there, which can hold every name of the ontology.
  private static String whereItFailed(String message) {
    String line = message.lines().findFirst().orElse(message);
    int expected = line.indexOf("Expected one of");
    return (expected < 0 ? line : line.substring(0, expected)).strip();
  }
}
