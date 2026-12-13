package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Default;
import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.OWLParserException;
import org.semanticweb.owlapi.manchestersyntax.renderer.ManchesterOWLSyntaxObjectRenderer;
import org.semanticweb.owlapi.manchestersyntax.renderer.ParserException;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObject;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.util.ShortFormProvider;
import org.semanticweb.owlapi.util.mansyntax.ManchesterOWLSyntaxParser;

/// Reads and writes class expressions in the Manchester syntax that Protégé uses, with the names
/// of the entities of one ontology and its imports, such as `Bird and not Flies` (see [Names]).
///
/// Not thread-safe: the OWLAPI parser keeps state between calls.
final class ManchesterSyntax {

  /// `SubClassOf`, `EquivalentTo` or `DisjointWith` between two class expressions, as Protégé
  /// writes these axioms.
  private static final Pattern RELATION =
      Pattern.compile("\\s+(SubClassOf|EquivalentTo|DisjointWith)\\s+", Pattern.CASE_INSENSITIVE);

  /// `EquivalentClasses:` or `DisjointClasses:` followed by a list of class expressions.
  private static final Pattern LIST =
      Pattern.compile("\\s*(EquivalentClasses|DisjointClasses)\\s*:(.*)", Pattern.CASE_INSENSITIVE);

  /// `a Type C`: a class assertion.
  private static final Pattern TYPE =
      Pattern.compile("\\s*(\\S+)\\s+Type\\s+(.+)", Pattern.CASE_INSENSITIVE);

  /// `a r b`: a role assertion, three names.
  private static final Pattern ROLE = Pattern.compile("\\s*(\\S+)\\s+(\\S+)\\s+(\\S+)\\s*");

  /// The forms a question can take, for messages.
  private static final String FORMS =
      "'C SubClassOf D', 'C EquivalentTo D', 'C DisjointWith D', 'EquivalentClasses: C1, C2, …',"
          + " 'DisjointClasses: C1, C2, …', 'a Type C' or 'a r b'";

  private static final OWLDataFactory FACTORY = OWLManager.getOWLDataFactory();

  private final ManchesterOWLSyntaxParser parser = OWLManager.createManchesterParser();
  private final Names names;

  /// A word that can be a name: a short name, a prefixed name or a full IRI in angle brackets.
  private static final Pattern NAME = Pattern.compile("[\\p{L}_][\\w:.\\-]*|<[^>]+>");

  /// The words of Manchester syntax that are not names.
  private static final Set<String> KEYWORDS =
      Set.of(
          "and", "or", "not", "some", "only", "value", "min", "max", "exactly", "that", "self",
          "inverse");

  /// Syntax for the names of the entities in the ontology and its imports (see [Names]).
  ManchesterSyntax(OWLOntology ontology) {
    names = new Names(ontology);
    parser.setOWLEntityChecker(names);
    parser.setDefaultOntology(ontology);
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
              + unknownName(e)
                  .orElseGet(() ->
                      whereItFailed(Objects.requireNonNullElse(e.getMessage(), "no details"))),
          e);
    }
  }

  /// `the ontology has no class named X`, when the parser stopped at a word where it expected
  /// the name of a class, property or individual. That word is then a name the ontology does
  /// not have, which is a more common mistake than a mistake in the syntax.
  private static Optional<String> unknownName(OWLParserException e) {
    if (!(e instanceof ParserException failure)
        || !NAME.matcher(failure.getCurrentToken()).matches()
        || KEYWORDS.contains(failure.getCurrentToken().toLowerCase(Locale.ROOT))) {
      return Optional.empty();
    }
    List<String> kinds = new ArrayList<>();
    if (failure.isClassNameExpected()) {
      kinds.add("class");
    }
    if (failure.isObjectPropertyNameExpected()) {
      kinds.add("object property");
    }
    if (failure.isIndividualNameExpected()) {
      kinds.add("individual");
    }
    if (kinds.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        "the ontology has no "
            + String.join(" or ", kinds)
            + " named "
            + failure.getCurrentToken()
            + " (column "
            + failure.getColumnNumber()
            + ")");
  }

  /// A question written as one axiom: `C SubClassOf D`, `C EquivalentTo D`, `C DisjointWith D`,
  /// `EquivalentClasses: C1, …, Cn`, `DisjointClasses: C1, …, Cn`, `a Type C`, or `a r b`. The
  /// keywords can be written in any capitalisation.
  ///
  /// @throws CommandFailedException if the text is none of these, or a name in it is unknown
  Question question(String text) {
    Matcher list = LIST.matcher(text);
    if (list.matches()) {
      return listQuestion(list.group(1), list.group(2), text);
    }
    // Spaces at both ends, so that a keyword with nothing before or after it is still found.
    String padded = " " + text + " ";
    Matcher relation = RELATION.matcher(padded);
    if (relation.find()) {
      String left = padded.substring(0, relation.start()).strip();
      String right = padded.substring(relation.end()).strip();
      if (left.isEmpty() || right.isEmpty()) {
        throw new CommandFailedException(
            "The question has no class on the "
                + (left.isEmpty() ? "left" : "right")
                + " of "
                + relation.group(1)
                + ": "
                + text);
      }
      Question.Relation kind =
          switch (relation.group(1).toLowerCase(Locale.ROOT)) {
            case "subclassof" -> Question.Relation.SUB_CLASS_OF;
            case "equivalentto" -> Question.Relation.EQUIVALENT;
            case "disjointwith" -> Question.Relation.DISJOINT;
            default ->
                throw new IllegalStateException(
                    "The pattern matched a keyword it does not name: " + relation.group(1));
          };
      return new Question.Classes(kind, List.of(classExpression(left), classExpression(right)));
    }
    Matcher type = TYPE.matcher(text);
    if (type.matches()) {
      OWLNamedIndividual individual = individual(type.group(1));
      OWLClassExpression concept = classExpression(type.group(2).strip());
      return new Question.Instance(
          FACTORY.getOWLClassAssertionAxiom(concept, individual), individual, concept);
    }
    Matcher role = ROLE.matcher(text);
    if (role.matches()) {
      return roleQuestion(role.group(1), role.group(2), role.group(3));
    }
    throw new CommandFailedException("Expected a question such as " + FORMS + ": " + text);
  }

  private Question listQuestion(String keyword, String list, String text) {
    List<OWLClassExpression> classes = new ArrayList<>();
    for (String item : topLevelItems(list)) {
      if (item.isBlank()) {
        throw new CommandFailedException("The list has an empty item: " + text);
      }
      classes.add(classExpression(item.strip()));
    }
    if (classes.size() < 2) {
      throw new CommandFailedException("The list needs at least two classes: " + text);
    }
    Question.Relation kind =
        keyword.equalsIgnoreCase("EquivalentClasses")
            ? Question.Relation.EQUIVALENT
            : Question.Relation.DISJOINT;
    return new Question.Classes(kind, classes);
  }

  /// `a r b`: whether a is an instance of `r value b`, which means the same as the assertion.
  private Question roleQuestion(String subjectName, String roleName, String objectName) {
    OWLNamedIndividual subject = individual(subjectName);
    OWLObjectProperty role = names.getOWLObjectProperty(roleName);
    if (role == null) {
      throw new CommandFailedException(
          "Expected a question such as "
              + FORMS
              + ", but the ontology has no object property named "
              + roleName);
    }
    OWLNamedIndividual object = individual(objectName);
    return new Question.Instance(
        FACTORY.getOWLObjectPropertyAssertionAxiom(role, subject, object),
        subject,
        FACTORY.getOWLObjectHasValue(role, object));
  }

  /// The items of a comma-separated list, ignoring commas inside brackets or braces, which
  /// belong to a class expression such as `{a, b}`.
  private static List<String> topLevelItems(String list) {
    List<String> items = new ArrayList<>();
    int depth = 0;
    int start = 0;
    for (int i = 0; i < list.length(); i++) {
      char c = list.charAt(i);
      if (c == '(' || c == '{' || c == '[') {
        depth++;
      } else if (c == ')' || c == '}' || c == ']') {
        depth--;
      } else if (c == ',' && depth == 0) {
        items.add(list.substring(start, i));
        start = i + 1;
      }
    }
    items.add(list.substring(start));
    return items;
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

  /// The question, with the keywords in Protégé's capitalisation.
  String render(Question question) {
    return switch (question) {
      case Question.Classes(Question.Relation relation, List<OWLClassExpression> classes) -> {
        if (classes.size() == 2) {
          String keyword =
              switch (relation) {
                case SUB_CLASS_OF -> "SubClassOf";
                case EQUIVALENT -> "EquivalentTo";
                case DISJOINT -> "DisjointWith";
              };
          yield render(classes.getFirst()) + " " + keyword + " " + render(classes.getLast());
        }
        List<String> rendered = new ArrayList<>();
        for (OWLClassExpression c : classes) {
          rendered.add(render(c));
        }
        String keyword =
            relation == Question.Relation.EQUIVALENT ? "EquivalentClasses" : "DisjointClasses";
        yield keyword + ": " + String.join(", ", rendered);
      }
      case Question.Instance instance -> render(instance.asked());
    };
  }

  /// Where OWLAPI's parser failed, such as `Encountered Flyer at line 1 column 13.`, without the
  /// list of everything it expected there, which can hold every name of the ontology.
  private static String whereItFailed(String message) {
    String line = message.lines().findFirst().orElse(message);
    int expected = line.indexOf("Expected one of");
    return (expected < 0 ? line : line.substring(0, expected)).strip();
  }
}
