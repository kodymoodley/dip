package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLLogicalAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/// A defeasible knowledge base K = ⟨T, D, A⟩ (docs/algorithms.md, Section 1).
///
/// All three parts are sets: an element given more than once is kept once, in the place where it
/// first appears. This matters for lexicographic closure, which counts defaults. Strict axioms
/// and assertions are kept without their annotations, so two knowledge bases that differ only in
/// annotations are equal. All three keep the order in which they were given, so that answers
/// come out in the same order on every run, but the order plays no part in equality.
///
/// Instances are immutable and safe to share between threads.
///
/// @param strictAxioms the strict TBox and RBox axioms T: logical axioms that are not assertions
/// @param defaults the defaults D, without duplicates
/// @param assertions the ABox A: class, property, same-individual and different-individuals
///     assertions
public record KnowledgeBase(
    SequencedSet<OWLAxiom> strictAxioms,
    SequencedSet<Default> defaults,
    SequencedSet<OWLAxiom> assertions) {

  /// The namespace of DIP's annotation properties.
  static final String DIP_NAMESPACE = "http://cair.org.za/";

  /// The annotation property that marks an axiom as defeasible (docs/algorithms.md, Section 2).
  public static final IRI DEFEASIBLE_PROPERTY = IRI.create(DIP_NAMESPACE + "defeasible");

  private static final OWLAnnotationProperty DEFEASIBLE =
      Concepts.factory().getOWLAnnotationProperty(DEFEASIBLE_PROPERTY);

  /// The namespace of the names OWLAPI's parsers make up for parts they cannot read.
  private static final String PARSER_ERROR_NAMESPACE = "http://org.semanticweb.owlapi/error#";

  /// Makes a knowledge base from its three parts, removing duplicate defaults and the
  /// annotations of strict axioms and assertions.
  ///
  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a strict axiom is an assertion or not a logical axiom,
  ///     or if an assertion is not an ABox axiom
  public KnowledgeBase {
    strictAxioms = withoutAnnotations(strictAxioms);
    defaults = Ordered.copyOf(defaults);
    assertions = withoutAnnotations(assertions);
    for (OWLAxiom axiom : strictAxioms) {
      if (!axiom.isLogicalAxiom() || isAssertion(axiom)) {
        throw new IllegalArgumentException("Not a strict TBox or RBox axiom: " + axiom);
      }
    }
    for (OWLAxiom axiom : assertions) {
      if (!isAssertion(axiom)) {
        throw new IllegalArgumentException("Not an ABox assertion: " + axiom);
      }
    }
  }

  /// A knowledge base from collections of any kind, in their order (see the canonical
  /// constructor).
  ///
  /// @param strictAxioms the strict TBox and RBox axioms T
  /// @param defaults the defaults D
  /// @param assertions the ABox A
  /// @return the knowledge base
  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a strict axiom is an assertion or not a logical axiom,
  ///     or if an assertion is not an ABox axiom
  public static KnowledgeBase of(
      Collection<? extends OWLAxiom> strictAxioms,
      Collection<Default> defaults,
      Collection<? extends OWLAxiom> assertions) {
    return new KnowledgeBase(
        Ordered.copyOf(strictAxioms), Ordered.copyOf(defaults), Ordered.copyOf(assertions));
  }

  /// Reads the knowledge base in an ontology and its imports (docs/algorithms.md, Section 2).
  ///
  /// An axiom is a default when it carries the annotation [#DEFEASIBLE_PROPERTY] with a literal
  /// that means true (see [#meansTrue]). Each defeasible axiom gives defaults as follows:
  ///
  /// - `SubClassOf(C D)` gives `C ⊑~ D`.
  /// - `DisjointClasses(C1 … Cn)` gives `Ci ⊔ Cj ⊑~ ¬(Ci ⊓ Cj)` for each pair `i < j`.
  /// - `EquivalentClasses(C1 … Cn)` gives the one default `C1 ⊔ … ⊔ Cn ⊑~ C1 ⊓ … ⊓ Cn`.
  ///
  /// Every other logical axiom is strict or, if it is an assertion, part of the ABox.
  /// Non-logical axioms, such as declarations and annotation assertions, are ignored. The
  /// ontology is not changed.
  ///
  /// @param ontology the ontology to read
  /// @return the knowledge base, with the axioms in the same order on every run
  /// @throws NullPointerException if `ontology` is null
  /// @throws IllegalArgumentException if an axiom of any other type is marked defeasible; the
  ///     message lists every such axiom
  public static KnowledgeBase from(OWLOntology ontology) {
    Objects.requireNonNull(ontology, "ontology");
    Set<OWLAxiom> strictAxioms = new LinkedHashSet<>();
    List<Default> defaults = new ArrayList<>();
    Set<OWLAxiom> assertions = new LinkedHashSet<>();
    List<OWLAxiom> unsupported = new ArrayList<>();
    // Sorted so that the order of the axioms, and so of everything computed from them, is the
    // same on every run.
    for (OWLLogicalAxiom axiom : ontology.logicalAxioms(Imports.INCLUDED).sorted().toList()) {
      if (isDefeasible(axiom)) {
        Default.forClassAxiom(axiom)
            .ifPresentOrElse(defaults::addAll, () -> unsupported.add(axiom));
      } else if (isAssertion(axiom)) {
        assertions.add(axiom);
      } else {
        strictAxioms.add(axiom);
      }
    }
    if (!unsupported.isEmpty()) {
      throw new IllegalArgumentException(
          "Only SubClassOf, DisjointClasses and EquivalentClasses axioms can be defeasible. "
              + "These axioms are marked defeasible:"
              + unsupported.stream().map(a -> "\n  " + a).collect(Collectors.joining()));
    }
    return of(strictAxioms, defaults, assertions);
  }

  private static boolean isAssertion(OWLAxiom axiom) {
    return axiom.isOfType(AxiomType.ABoxAxiomTypes);
  }

  private static boolean isDefeasible(OWLAxiom axiom) {
    return axiom
        .annotations(DEFEASIBLE)
        .anyMatch(annotation ->
            annotation
                .getValue()
                .asLiteral()
                .map(literal -> meansTrue(literal.getLiteral()))
                .orElse(false));
  }

  /// Whether the text of a literal means true: `true` in any mix of capitals and small letters,
  /// or `1`, with any spaces around it. The datatype is not checked. `true` and `1` are the two
  /// ways to write true in `xsd:boolean`; other capitalisations are accepted because people
  /// write them by hand (docs/algorithms.md, Section 2).
  static boolean meansTrue(String text) {
    String value = text.strip();
    return value.equalsIgnoreCase("true") || value.equals("1");
  }

  /// Whether the text of a literal means false, in the same way as [#meansTrue]: `false` or `0`.
  static boolean meansFalse(String text) {
    String value = text.strip();
    return value.equalsIgnoreCase("false") || value.equals("0");
  }

  /// Problems in the ontology that do not stop DIP from reading it, but that may mean the
  /// knowledge base is not what its author meant. Each warning is one sentence. [#from] reads
  /// the ontology the same way whether or not there are warnings. The warnings are:
  ///
  /// - An axiom marked defeasible with a value that is neither true nor false, such as `yes`:
  ///   it is read as strict (docs/algorithms.md, Section 2).
  /// - A name that OWLAPI's parser made up for something it could not read, such as a
  ///   restriction with no property. Such names start with `http://org.semanticweb.owlapi/error#`.
  /// - Statements read as annotations because their property is not declared, and whose value
  ///   is an individual, not text. In RDF, a role assertion whose role is not declared is read
  ///   this way, and DIP ignores annotations. Undeclared properties with text values, such as
  ///   `dc:title`, are common and are not reported.
  /// - Strict axioms or defaults that use nominals, `Self`, role chains, keys or SWRL rules. The
  ///   results that DIP relies on are proved for ALC and stated to carry over up to SHIQ
  ///   (docs/algorithms.md, Section 1).
  ///
  /// @param ontology the ontology, with its imports
  /// @return the warnings, in the same order on every run; empty when there are none
  /// @throws NullPointerException if `ontology` is null
  public static List<String> warnings(OWLOntology ontology) {
    Objects.requireNonNull(ontology, "ontology");
    List<String> found = new ArrayList<>();
    List<OWLLogicalAxiom> logical = ontology.logicalAxioms(Imports.INCLUDED).sorted().toList();
    for (OWLLogicalAxiom axiom : logical) {
      unclearDefeasibleValue(axiom).ifPresent(found::add);
    }
    found.addAll(
        ontology
            .signature(Imports.INCLUDED)
            .map(entity -> entity.getIRI().toString())
            .filter(iri -> iri.startsWith(PARSER_ERROR_NAMESPACE))
            .sorted()
            .map(iri ->
                "The parser could not read part of the ontology and named it <"
                    + iri
                    + ">, so an axiom that uses this name does not say what was meant.")
            .toList());
    found.addAll(undeclaredAnnotationProperties(ontology));
    List<String> beyondShiq =
        logical.stream()
            .filter(axiom -> !isAssertion(axiom))
            .flatMap(KnowledgeBase::constructsBeyondShiq)
            .distinct()
            .sorted()
            .toList();
    if (!beyondShiq.isEmpty()) {
      found.add(
          "The strict axioms or defaults use "
              + String.join(", ", beyondShiq)
              + ". The results DIP relies on are proved for ALC and stated to carry over up to"
              + " SHIQ (docs/algorithms.md, Section 1), so they may not hold here.");
    }
    return List.copyOf(found);
  }

  /// A warning if the axiom is marked defeasible with a value that means neither true nor false.
  private static Optional<String> unclearDefeasibleValue(OWLAxiom axiom) {
    return axiom
        .annotations(DEFEASIBLE)
        .map(annotation -> annotation.getValue().asLiteral().map(OWLLiteral::getLiteral))
        .filter(value -> value.map(text -> !meansTrue(text) && !meansFalse(text)).orElse(true))
        .findFirst()
        .map(value ->
            "The axiom "
                + axiom.getAxiomWithoutAnnotations()
                + " is marked defeasible with "
                + value
                    .map(text -> "the value \"" + text + "\"")
                    .orElse("a value that is not a literal")
                + ", which is neither true nor false, so it is read as strict.");
  }

  /// One warning for each property that annotation assertions use with an individual as the
  /// value, as a role assertion has, but that is not declared as an annotation property and is
  /// not one of the standard ones, such as `rdfs:seeAlso`. A text value cannot come from a role
  /// assertion, so properties such as `dc:title` are left out.
  private static List<String> undeclaredAnnotationProperties(OWLOntology ontology) {
    Map<OWLAnnotationProperty, Long> uses =
        ontology
            .axioms(AxiomType.ANNOTATION_ASSERTION, Imports.INCLUDED)
            .filter(assertion -> !assertion.getValue().isLiteral())
            .map(OWLAnnotationAssertionAxiom::getProperty)
            .filter(property -> !property.isBuiltIn())
            .filter(property -> !ontology.isDeclared(property, Imports.INCLUDED))
            .collect(
                Collectors.groupingBy(property -> property, TreeMap::new, Collectors.counting()));
    List<String> found = new ArrayList<>();
    for (Map.Entry<OWLAnnotationProperty, Long> use : uses.entrySet()) {
      found.add(
          use.getValue()
              + " statement(s) with the property "
              + use.getKey().getIRI()
              + " were read as annotations, which DIP ignores, because the property is not"
              + " declared. If it is a role, declare it as an object property.");
    }
    return found;
  }

  /// The constructs beyond SHIQ that the axiom uses, in words.
  private static Stream<String> constructsBeyondShiq(OWLAxiom axiom) {
    Stream<String> ofAxiom =
        Stream.of(
                Map.entry(AxiomType.SUB_PROPERTY_CHAIN_OF, "role chains"),
                Map.entry(AxiomType.HAS_KEY, "keys"),
                Map.entry(AxiomType.SWRL_RULE, "SWRL rules"))
            .filter(type -> axiom.isOfType(type.getKey()))
            .map(Map.Entry::getValue);
    Stream<String> ofConcepts =
        axiom.nestedClassExpressions().flatMap(concept -> beyondShiq(concept).stream());
    return Stream.concat(ofAxiom, ofConcepts);
  }

  /// The construct beyond SHIQ that the concept itself is, not counting its parts, if any.
  private static Optional<String> beyondShiq(OWLClassExpression concept) {
    return switch (concept.getClassExpressionType()) {
      case OBJECT_ONE_OF, OBJECT_HAS_VALUE -> Optional.of("nominals");
      case OBJECT_HAS_SELF -> Optional.of("Self");
      // Every other constructor is within SHIQ.
      default -> Optional.empty();
    };
  }

  /// An unmodifiable copy in the same order, with every axiom's annotations removed.
  ///
  /// @throws NullPointerException if an axiom is null
  private static SequencedSet<OWLAxiom> withoutAnnotations(Set<OWLAxiom> axioms) {
    List<OWLAxiom> stripped = new ArrayList<>();
    for (OWLAxiom axiom : axioms) {
      stripped.add(Objects.requireNonNull(axiom, "axiom").getAxiomWithoutAnnotations());
    }
    return Ordered.copyOf(stripped);
  }
}
