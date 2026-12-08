package io.github.kodymoodley.dip.benchmarks;

import io.github.kodymoodley.dip.Default;
import io.github.kodymoodley.dip.KnowledgeBase;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;

/// Knowledge bases of a chosen size, the same on every run.
final class Generated {

  static final OWLDataFactory DF = OWLManager.getOWLDataFactory();
  private static final String NAMESPACE = "urn:dip:benchmark#";

  private Generated() {}

  static OWLClass cls(String name) {
    return DF.getOWLClass(IRI.create(NAMESPACE + name));
  }

  static OWLNamedIndividual individual(int i) {
    return DF.getOWLNamedIndividual(IRI.create(NAMESPACE + "i" + i));
  }

  /// A chain of kinds `K(n-1) ⊑ … ⊑ K1 ⊑ K0`. Each kind usually flies when its parent usually
  /// does not, and the other way round, so there are `kinds` ranks. Each kind also usually has
  /// its own property `Q(i)`, which plays no part in the conflict: rational closure loses it for
  /// the more specific kinds, and relevant and lexicographic closure keep it.
  static KnowledgeBase taxonomy(int kinds) {
    List<OWLAxiom> strict = new ArrayList<>();
    List<Default> defaults = new ArrayList<>();
    OWLClass flies = cls("Flies");
    for (int i = 0; i < kinds; i++) {
      OWLClass kind = cls("K" + i);
      if (i > 0) {
        strict.add(DF.getOWLSubClassOfAxiom(kind, cls("K" + (i - 1))));
      }
      OWLClassExpression value = i % 2 == 0 ? flies : DF.getOWLObjectComplementOf(flies);
      defaults.add(new Default(kind, value));
      defaults.add(new Default(kind, cls("Q" + i)));
    }
    return KnowledgeBase.of(strict, defaults, Set.of());
  }

  /// Penguins and fish: birds usually fly, have wings and eat nothing that swims; penguins are
  /// birds that usually do not fly; fish usually swim. Individual `i` is a penguin when `i` is
  /// even and a fish when it is odd. When `linked`, each individual eats the next one, so the
  /// order in which individuals get their defaults matters.
  static KnowledgeBase birds(int individuals, boolean linked) {
    OWLClass bird = cls("Bird");
    OWLClass penguin = cls("Penguin");
    OWLClass fish = cls("Fish");
    OWLClass flies = cls("Flies");
    OWLClass swims = cls("Swims");
    OWLObjectProperty eats = DF.getOWLObjectProperty(IRI.create(NAMESPACE + "eats"));
    List<Default> defaults =
        List.of(
            new Default(bird, flies),
            new Default(bird, cls("HasWings")),
            new Default(
                bird, DF.getOWLObjectAllValuesFrom(eats, DF.getOWLObjectComplementOf(swims))),
            new Default(penguin, DF.getOWLObjectComplementOf(flies)),
            new Default(fish, swims));
    List<OWLAxiom> assertions = new ArrayList<>();
    for (int i = 0; i < individuals; i++) {
      assertions.add(DF.getOWLClassAssertionAxiom(i % 2 == 0 ? penguin : fish, individual(i)));
      if (linked && i + 1 < individuals) {
        assertions.add(
            DF.getOWLObjectPropertyAssertionAxiom(eats, individual(i), individual(i + 1)));
      }
    }
    return KnowledgeBase.of(Set.of(DF.getOWLSubClassOfAxiom(penguin, bird)), defaults, assertions);
  }
}
