package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDisjointClassesAxiom;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLLogicalAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/// A defeasible knowledge base K = ⟨T, D, A⟩ (docs/algorithms.md, Section 1).
///
/// The defaults form a set: a default given more than once is kept once, in the place where it
/// first appears. This matters for lexicographic closure, which counts defaults. Strict axioms
/// and assertions are kept without their annotations, so two knowledge bases that differ only in
/// annotations are equal. All three collections keep the order in which they were given.
///
/// Instances are immutable and safe to share between threads.
///
/// @param strictAxioms the strict TBox and RBox axioms T: logical axioms that are not assertions
/// @param defaults the defaults D, without duplicates
/// @param assertions the ABox A: class, property, same-individual and different-individuals
///     assertions
public record KnowledgeBase(
    Set<OWLAxiom> strictAxioms, List<Default> defaults, Set<OWLAxiom> assertions) {

  /// The annotation property that marks an axiom as defeasible (docs/algorithms.md, Section 2).
  public static final IRI DEFEASIBLE_PROPERTY = IRI.create("http://cair.org.za/defeasible");

  private static final OWLAnnotationProperty DEFEASIBLE =
      Concepts.factory().getOWLAnnotationProperty(DEFEASIBLE_PROPERTY);

  /// Makes a knowledge base from its three parts, removing duplicate defaults and the
  /// annotations of strict axioms and assertions.
  ///
  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a strict axiom is an assertion or not a logical axiom,
  ///     or if an assertion is not an ABox axiom
  public KnowledgeBase {
    strictAxioms = withoutAnnotations(strictAxioms);
    defaults = List.copyOf(new LinkedHashSet<>(defaults));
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
        switch (axiom) {
          case OWLSubClassOfAxiom s ->
              defaults.add(new Default(s.getSubClass(), s.getSuperClass()));
          // walkAllPairwise gives every pair once; walkPairwise gives only neighbouring pairs.
          case OWLDisjointClassesAxiom d ->
              defaults.addAll(d.walkAllPairwise(KnowledgeBase::disjointPairDefault));
          case OWLEquivalentClassesAxiom e ->
              defaults.add(
                  new Default(
                      Concepts.or(e.getOperandsAsList()), Concepts.and(e.getOperandsAsList())));
          default -> unsupported.add(axiom);
        }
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
    return new KnowledgeBase(strictAxioms, defaults, assertions);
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

  /// `Ci ⊔ Cj ⊑~ ¬(Ci ⊓ Cj)` for one pair of disjoint classes (Moodley's thesis, Lemma 23).
  private static Default disjointPairDefault(OWLClassExpression ci, OWLClassExpression cj) {
    List<OWLClassExpression> pair = List.of(ci, cj);
    return new Default(Concepts.or(pair), Concepts.not(Concepts.and(pair)));
  }

  /// An unmodifiable copy in the same order, with every axiom's annotations removed.
  private static Set<OWLAxiom> withoutAnnotations(Collection<OWLAxiom> axioms) {
    LinkedHashSet<OWLAxiom> copy = new LinkedHashSet<>();
    for (OWLAxiom axiom : axioms) {
      copy.add(Objects.requireNonNull(axiom, "axiom").getAxiomWithoutAnnotations());
    }
    return Collections.unmodifiableSequencedSet(copy);
  }
}
