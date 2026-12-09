package io.github.kodymoodley.dip.reference;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDisjointClassesAxiom;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLLogicalAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/// A defeasible knowledge base: strict TBox and RBox axioms, defaults, and ABox assertions.
record KnowledgeBase(Set<OWLAxiom> strict, List<Default> defaults, Set<OWLAxiom> abox) {

  /// The annotation property that marks an axiom as defeasible (docs/algorithms.md, Section 2).
  static final IRI DEFEASIBLE = IRI.create("http://cair.org.za/defeasible");

  /// Identical defaults are kept once: lexicographic closure counts defaults, so a duplicate
  /// would weigh twice.
  KnowledgeBase {
    strict = Set.copyOf(strict);
    defaults = List.copyOf(new LinkedHashSet<>(defaults));
    abox = Set.copyOf(abox);
  }

  /// Reads a knowledge base from an ontology. An axiom is defeasible when it carries the
  /// given annotation property with a literal whose text, without surrounding spaces, is `true`
  /// in any capitalisation or `1` (typed `xsd:boolean` or not).
  ///
  /// Following Moodley's thesis, Section 4.7 (docs/algorithms.md, Section 2): defeasible
  /// `DisjointClasses` gives `Ci or Cj |~ not (Ci and Cj)` for each pair of its classes
  /// (Lemma 23), and defeasible `EquivalentClasses(C1 ... Cn)` gives the one default
  /// `C1 or ... or Cn |~ C1 and ... and Cn` (Definition 53).
  ///
  /// @throws IllegalArgumentException if any other kind of axiom is marked defeasible
  static KnowledgeBase from(OWLOntology ontology, IRI defeasibleProperty) {
    OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
    Set<OWLAxiom> strict = new LinkedHashSet<>();
    List<Default> defaults = new ArrayList<>();
    Set<OWLAxiom> abox = new LinkedHashSet<>();
    for (OWLLogicalAxiom axiom : ontology.getLogicalAxioms(Imports.INCLUDED)) {
      if (isDefeasible(axiom, defeasibleProperty)) {
        defaults.addAll(toDefaults(axiom, df));
      } else if (axiom.isOfType(AxiomType.ABoxAxiomTypes)) {
        abox.add(axiom.getAxiomWithoutAnnotations());
      } else {
        strict.add(axiom.getAxiomWithoutAnnotations());
      }
    }
    return new KnowledgeBase(strict, defaults, abox);
  }

  private static boolean isDefeasible(OWLAxiom axiom, IRI property) {
    return axiom
        .annotations()
        .anyMatch(a ->
            a.getProperty().getIRI().equals(property)
                && a.getValue()
                    .asLiteral()
                    .map(l ->
                        l.getLiteral().strip().equalsIgnoreCase("true")
                            || l.getLiteral().strip().equals("1"))
                    .orElse(false));
  }

  /// The defaults a defeasible class axiom gives.
  ///
  /// @throws IllegalArgumentException for an axiom of any other type
  static List<Default> toDefaults(OWLAxiom axiom, OWLDataFactory df) {
    return switch (axiom) {
      case OWLSubClassOfAxiom s -> List.of(new Default(s.getSubClass(), s.getSuperClass()));
      case OWLDisjointClassesAxiom d ->
          pairs(d.getOperandsAsList()).stream()
              .map(p ->
                  new Default(
                      df.getOWLObjectUnionOf(p.getFirst(), p.getLast()),
                      df.getOWLObjectComplementOf(
                          df.getOWLObjectIntersectionOf(p.getFirst(), p.getLast()))))
              .toList();
      case OWLEquivalentClassesAxiom e ->
          List.of(
              new Default(
                  df.getOWLObjectUnionOf(e.getOperandsAsList()),
                  df.getOWLObjectIntersectionOf(e.getOperandsAsList())));
      default ->
          throw new IllegalArgumentException(
              "Only SubClassOf, DisjointClasses and EquivalentClasses can be defeasible: " + axiom);
    };
  }

  /// Every pair of distinct operands, each pair once.
  private static List<List<OWLClassExpression>> pairs(List<OWLClassExpression> operands) {
    List<List<OWLClassExpression>> result = new ArrayList<>();
    for (int i = 0; i < operands.size(); i++) {
      for (int j = i + 1; j < operands.size(); j++) {
        result.add(List.of(operands.get(i), operands.get(j)));
      }
    }
    return result;
  }
}
