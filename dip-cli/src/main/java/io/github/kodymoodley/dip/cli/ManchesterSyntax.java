package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Default;
import java.io.StringWriter;
import java.io.Writer;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.OWLParserException;
import org.semanticweb.owlapi.manchestersyntax.renderer.ManchesterOWLSyntaxObjectRenderer;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObject;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.util.ShortFormProvider;
import org.semanticweb.owlapi.util.mansyntax.ManchesterOWLSyntaxParser;

/// Reads and writes class expressions in the Manchester syntax that Protégé uses, with the names
/// of the entities of one ontology and its imports, such as `Bird and not Flies` (see [Names]).
///
/// Not thread-safe: the OWLAPI parser keeps state between calls.
final class ManchesterSyntax {

  /// A question about two classes: `SubClassOf`, `EquivalentTo` or `DisjointWith` between two
  /// class expressions, as Protégé writes these axioms. The keyword can be written in any
  /// capitalisation.
  private static final Pattern RELATION =
      Pattern.compile("\\s+(SubClassOf|EquivalentTo|DisjointWith)\\s+", Pattern.CASE_INSENSITIVE);

  private final ManchesterOWLSyntaxParser parser = OWLManager.createManchesterParser();
  private final Names names;

  /// Syntax for the names of the entities in the ontology and its imports (see [Names]).
  ManchesterSyntax(OWLOntology ontology) {
    names = new Names(ontology);
    parser.setOWLEntityChecker(names);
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
  /// @throws CommandFailedException if the text is not a class expression over the names of
  ///     the ontology, or uses a short name that more than one entity of its kind has
  OWLClassExpression classExpression(String text) {
    parser.setStringToParse(text);
    try {
      return parser.parseClassExpression();
    } catch (OWLParserException e) {
      throw new CommandFailedException(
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
  /// @throws CommandFailedException if the text is not of one of these forms
  ClassQuestion classQuestion(String text) {
    // Spaces at both ends, so that a keyword with nothing before or after it is still found.
    String padded = " " + text + " ";
    Matcher matcher = RELATION.matcher(padded);
    if (!matcher.find()) {
      throw new CommandFailedException(
          "Expected a question such as 'Penguin SubClassOf not Flies', with SubClassOf,"
              + " EquivalentTo or DisjointWith between two classes: "
              + text);
    }
    var relation = Relation.fromKeyword(matcher.group(1));
    String left = padded.substring(0, matcher.start()).strip();
    String right = padded.substring(matcher.end()).strip();
    if (left.isEmpty() || right.isEmpty()) {
      throw new CommandFailedException(
          "The question has no class on the "
              + (left.isEmpty() ? "left" : "right")
              + " of "
              + relation.keyword()
              + ": "
              + text);
    }
    return new ClassQuestion(classExpression(left), relation, classExpression(right));
  }

  /// The individual of the ontology with this name (see [Names]).
  ///
  /// @throws CommandFailedException if the ontology has no individual with this name, or if
  ///     the name is a short name that more than one individual has
  OWLNamedIndividual individual(String name) {
    OWLNamedIndividual individual = names.getOWLIndividual(name);
    if (individual == null) {
      throw new CommandFailedException("The ontology has no individual named " + name);
    }
    return individual;
  }

  /// The object in Manchester syntax, on one line, with names written as [Names] writes them,
  /// such as `not (Flies)`.
  String render(OWLObject object) {
    var text = new StringWriter();
    object.accept(new OneLineRenderer(text, names));
    return text.toString();
  }

  /// OWLAPI's Manchester syntax renderer, which breaks long expressions over several lines
  /// unless told not to. Only a subclass can tell it, because the setting is protected.
  private static final class OneLineRenderer extends ManchesterOWLSyntaxObjectRenderer {

    OneLineRenderer(Writer writer, ShortFormProvider names) {
      super(writer, names);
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
