package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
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
/// first appears. This matters for lexicographic closure, which counts defaults.
///
/// Instances are immutable and safe to share between threads.
///
/// @param strict the strict TBox and RBox axioms T: logical axioms that are not assertions
/// @param defaults the defaults D, without duplicates
/// @param assertions the ABox A: class, property, same-individual and different-individuals
///     assertions
public record KnowledgeBase(Set<OWLAxiom> strict, List<Default> defaults, Set<OWLAxiom> assertions) {

  /// The annotation property that marks an axiom as defeasible (docs/algorithms.md, Section 2).
  public static final IRI DEFEASIBLE_PROPERTY = IRI.create("http://cair.org.za/defeasible");

  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a strict axiom is an assertion or not a logical axiom,
  ///     or if an assertion is not an ABox axiom
  public KnowledgeBase {
    strict = Set.copyOf(strict);
    defaults = List.copyOf(new LinkedHashSet<>(defaults));
    assertions = Set.copyOf(assertions);
    for (OWLAxiom axiom : strict) {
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
  /// whose text is `true`, typed `xsd:boolean` or not. Each defeasible axiom gives defaults as
  /// follows:
  ///
  /// - `SubClassOf(C D)` gives `C ⊑~ D`.
  /// - `DisjointClasses(C1 … Cn)` gives `Ci ⊔ Cj ⊑~ ¬(Ci ⊓ Cj)` for each pair `i < j`.
  /// - `EquivalentClasses(C1 … Cn)` gives the one default `C1 ⊔ … ⊔ Cn ⊑~ C1 ⊓ … ⊓ Cn`.
  ///
  /// Every other logical axiom is strict or, if it is an assertion, part of the ABox. Annotations
  /// are removed from strict axioms and assertions. Non-logical axioms, such as declarations and
  /// annotation assertions, are ignored. The ontology is not changed.
  ///
  /// @throws IllegalArgumentException if an axiom of any other type is marked defeasible; the
  ///     message lists every such axiom
  public static KnowledgeBase from(OWLOntology ontology) {
    Objects.requireNonNull(ontology, "ontology");
    Set<OWLAxiom> strict = new LinkedHashSet<>();
    List<Default> defaults = new ArrayList<>();
    Set<OWLAxiom> assertions = new LinkedHashSet<>();
    List<OWLAxiom> unsupported = new ArrayList<>();
    // Sorted so that the order of the defaults, and so of everything computed from them,
    // is the same on every run.
    for (OWLLogicalAxiom axiom : ontology.logicalAxioms(Imports.INCLUDED).sorted().toList()) {
      if (!isDefeasible(axiom)) {
        (isAssertion(axiom) ? assertions : strict).add(axiom.getAxiomWithoutAnnotations());
      } else {
        switch (axiom) {
          case OWLSubClassOfAxiom s -> defaults.add(new Default(s.getSubClass(), s.getSuperClass()));
          case OWLDisjointClassesAxiom d -> defaults.addAll(pairwiseDisjoint(d.getOperandsAsList()));
          case OWLEquivalentClassesAxiom e -> defaults.add(
              new Default(Concepts.or(e.getOperandsAsList()), Concepts.and(e.getOperandsAsList())));
          default -> unsupported.add(axiom);
        }
      }
    }
    if (!unsupported.isEmpty()) {
      throw new IllegalArgumentException(
          "Only SubClassOf, DisjointClasses and EquivalentClasses axioms can be defeasible. "
              + "These axioms are marked defeasible:"
              + unsupported.stream().map(a -> "\n  " + a).collect(Collectors.joining()));
    }
    return new KnowledgeBase(strict, defaults, assertions);
  }

  private static boolean isAssertion(OWLAxiom axiom) {
    return axiom.isOfType(AxiomType.ABoxAxiomTypes);
  }

  private static boolean isDefeasible(OWLAxiom axiom) {
    return axiom.annotations().anyMatch(annotation ->
        annotation.getProperty().getIRI().equals(DEFEASIBLE_PROPERTY)
            && annotation.getValue().asLiteral().map(l -> l.getLiteral().equals("true")).orElse(false));
  }

  /// `Ci ⊔ Cj ⊑~ ¬(Ci ⊓ Cj)` for each pair `i < j` (Moodley's thesis, Lemma 23).
  private static List<Default> pairwiseDisjoint(List<OWLClassExpression> classes) {
    List<Default> result = new ArrayList<>();
    for (int i = 0; i < classes.size(); i++) {
      for (int j = i + 1; j < classes.size(); j++) {
        List<OWLClassExpression> pair = List.of(classes.get(i), classes.get(j));
        result.add(new Default(Concepts.or(pair), Concepts.not(Concepts.and(pair))));
      }
    }
    return result;
  }
}
