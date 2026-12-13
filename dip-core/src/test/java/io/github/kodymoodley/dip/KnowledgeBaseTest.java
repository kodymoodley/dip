package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.individual;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLOntologyManager;

class KnowledgeBaseTest {

  private static final OWLClass A = cls("A");
  private static final OWLClass B = cls("B");
  private static final OWLClass C = cls("C");

  @Nested
  class Construction {

    @Test
    void aDefaultGivenTwiceIsKeptOnceInItsFirstPlace() {
      var ab = new Default(A, B);
      var bc = new Default(B, C);
      var kb = KnowledgeBase.of(Set.of(), List.of(ab, bc, ab), Set.of());
      assertThat(kb.defaults()).containsExactly(ab, bc);
    }

    @Test
    void laterChangesToTheInputDoNotChangeTheKnowledgeBase() {
      List<Default> defaults = new ArrayList<>(List.of(new Default(A, B)));
      Set<OWLAxiom> strictAxioms = new HashSet<>(Set.of(sub(A, C)));
      var kb = KnowledgeBase.of(strictAxioms, defaults, Set.of());
      defaults.add(new Default(B, C));
      strictAxioms.add(sub(B, C));
      assertThat(kb.defaults()).hasSize(1);
      assertThat(kb.strictAxioms()).hasSize(1);
    }

    @Test
    void annotationsAreRemovedFromStrictAxiomsAndAssertions() {
      var comment = Set.of(DF.getRDFSComment("why"));
      var assertion = DF.getOWLClassAssertionAxiom(A, individual("a"));
      var kb =
          KnowledgeBase.of(
              Set.of(DF.getOWLSubClassOfAxiom(A, B, comment)),
              List.of(),
              Set.of(assertion.getAnnotatedAxiom(comment)));
      assertThat(kb).isEqualTo(KnowledgeBase.of(Set.of(sub(A, B)), List.of(), Set.of(assertion)));
    }

    @Test
    void theOrderOfTheAxiomsIsKept() {
      var given = new LinkedHashSet<OWLAxiom>(List.of(sub(C, A), sub(A, B), sub(B, C)));
      assertThat(KnowledgeBase.of(given, List.of(), Set.of()).strictAxioms())
          .containsExactly(sub(C, A), sub(A, B), sub(B, C));
    }

    @Test
    void anAssertionIsNotAStrictAxiom() {
      assertThatIllegalArgumentException()
          .isThrownBy(() ->
              KnowledgeBase.of(
                  Set.of(DF.getOWLClassAssertionAxiom(A, individual("a"))), List.of(), Set.of()))
          .withMessageContaining("Not a strict TBox or RBox axiom");
    }

    @Test
    void aDeclarationIsNotAStrictAxiom() {
      assertThatIllegalArgumentException()
          .isThrownBy(
              () -> KnowledgeBase.of(Set.of(DF.getOWLDeclarationAxiom(A)), List.of(), Set.of()));
    }

    @Test
    void aTBoxAxiomIsNotAnAssertion() {
      assertThatIllegalArgumentException()
          .isThrownBy(() -> KnowledgeBase.of(Set.of(), List.of(), Set.of(sub(A, B))))
          .withMessageContaining("Not an ABox assertion");
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose
    void nullDefaultIsRejected() {
      List<Default> defaults = new ArrayList<>();
      defaults.add(null);
      assertThatNullPointerException()
          .isThrownBy(() -> KnowledgeBase.of(Set.of(), defaults, Set.of()));
    }
  }

  @Nested
  class ReadingAnOntology {

    @Test
    void subClassOfMarkedTrueAsBooleanIsADefault() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B)
                  """));
      assertThat(kb.defaults()).containsExactly(new Default(A, B));
      assertThat(kb.strictAxioms()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "\"true\"",
          "\"True\"",
          "\"TRUE\"^^xsd:boolean",
          "\" true \"",
          "\"1\"^^xsd:boolean",
          "\"1\"",
          "\"true\"^^xsd:string",
          "\"true\"@en"
        })
    void aValueThatMeansTrueMakesAnAxiomDefeasible(String value) {
      var kb =
          KnowledgeBase.from(
              ontology("SubClassOf(Annotation(dip:defeasible %s) :A :B)".formatted(value)));
      assertThat(kb.defaults()).containsExactly(new Default(A, B));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "\"false\"^^xsd:boolean",
          "\"0\"^^xsd:boolean",
          "\"yes\"",
          "\"\"",
          "\"truely\"",
          "\"11\""
        })
    void aValueThatDoesNotMeanTrueLeavesAnAxiomStrict(String value) {
      var kb =
          KnowledgeBase.from(
              ontology("SubClassOf(Annotation(dip:defeasible %s) :A :B)".formatted(value)));
      assertThat(kb.defaults()).isEmpty();
      assertThat(kb.strictAxioms()).containsExactly(sub(A, B));
    }

    @Test
    void theLegacyAnnotationPropertyDoesNotMakeAnAxiomDefeasible() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(<http://cair.za.net/defeasible> "true"^^xsd:boolean) :A :B)
                  """));
      assertThat(kb.defaults()).isEmpty();
    }

    @Test
    void aCommentMentioningDefeasibleDoesNotMakeAnAxiomDefeasible() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(rdfs:comment "defeasible true") :A :B)
                  """));
      assertThat(kb.defaults()).isEmpty();
    }

    @Test
    void anIriValueDoesNotMakeAnAxiomDefeasible() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(dip:defeasible :true) :A :B)
                  """));
      assertThat(kb.defaults()).isEmpty();
    }

    @Test
    void strictAxiomsLoseTheirAnnotations() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(rdfs:comment "why") :A :B)
                  """));
      assertThat(kb.strictAxioms()).containsExactly(sub(A, B));
    }

    @Test
    void disjointClassesGivesOneDefaultPerPair() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  DisjointClasses(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B :C)
                  """));
      assertThat(kb.defaults())
          .containsExactlyInAnyOrder(
              new Default(Owl.or(A, B), Owl.not(Owl.and(A, B))),
              new Default(Owl.or(A, C), Owl.not(Owl.and(A, C))),
              new Default(Owl.or(B, C), Owl.not(Owl.and(B, C))));
    }

    @Test
    void equivalentClassesGivesOneDefault() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  EquivalentClasses(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B :C)
                  """));
      assertThat(kb.defaults()).containsExactly(new Default(Owl.or(A, B, C), Owl.and(A, B, C)));
    }

    /// OWLAPI reads `EquivalentClasses(A A)` as an axiom with the one class A.
    @Test
    void equivalenceOfAClassWithItselfGivesTheDefaultThatAlwaysHolds() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  EquivalentClasses(Annotation(dip:defeasible "true"^^xsd:boolean) :A :A)
                  """));
      assertThat(kb.defaults()).containsExactly(new Default(A, A));
    }

    @Test
    void theSameDefaultWithDifferentAnnotationsIsKeptOnce() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B)
                  SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) Annotation(rdfs:comment "again") :A :B)
                  """));
      assertThat(kb.defaults()).containsExactly(new Default(A, B));
    }

    @Test
    void otherDefeasibleAxiomTypesAreRejectedAndAllListed() {
      var ontology =
          ontology(
              """
              ObjectPropertyDomain(Annotation(dip:defeasible "true"^^xsd:boolean) :r :A)
              ClassAssertion(Annotation(dip:defeasible "true"^^xsd:boolean) :A :a)
              SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B)
              """);
      assertThatIllegalArgumentException()
          .isThrownBy(() -> KnowledgeBase.from(ontology))
          .withMessageContaining("ObjectPropertyDomain")
          .withMessageContaining("ClassAssertion")
          .withMessageNotContaining("SubClassOf(");
    }

    @Test
    void assertionsFormTheABox() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  ClassAssertion(:A :a)
                  ObjectPropertyAssertion(:r :a :b)
                  SubClassOf(:A :B)
                  """));
      assertThat(kb.assertions())
          .containsExactlyInAnyOrder(
              DF.getOWLClassAssertionAxiom(A, individual("a")),
              DF.getOWLObjectPropertyAssertionAxiom(
                  Owl.property("r"), individual("a"), individual("b")));
      assertThat(kb.strictAxioms()).containsExactly(sub(A, B));
    }

    @Test
    void declarationsAndAnnotationAssertionsAreIgnored() {
      var kb =
          KnowledgeBase.from(
              ontology(
                  """
                  Declaration(Class(:A))
                  AnnotationAssertion(rdfs:label :A "A")
                  """));
      assertThat(kb).isEqualTo(KnowledgeBase.of(Set.of(), List.of(), Set.of()));
    }

    @Test
    void importedAxiomsAreRead() {
      OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
      ontology(
          manager,
          "urn:test:imported",
          """
          SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) :A :B)
          SubClassOf(:B :C)
          """);
      var importing = ontology(manager, "urn:test:importing", "Import(<urn:test:imported>)");
      var kb = KnowledgeBase.from(importing);
      assertThat(kb.defaults()).containsExactly(new Default(A, B));
      assertThat(kb.strictAxioms()).containsExactly(sub(B, C));
    }

    @Test
    void theDisjointAndEquivalentTestCaseGivesSixDefaultsAndFiveStrictAxioms() {
      var kb =
          KnowledgeBase.from(
              TestCases.load(TestCases.FOLDER.resolve("defeasible-disjoint-equivalent.ofn")));
      // One default for the Mammal and EggLayer pair, Mammal ⊑~ HasFur, one for the Parent
      // equivalence, and one for each of the three pairs of Cat, Dog and Fish.
      assertThat(kb.defaults()).hasSize(6);
      assertThat(kb.strictAxioms()).hasSize(5);
    }

    @ParameterizedTest
    @MethodSource("io.github.kodymoodley.dip.TestCases#ontologyFiles")
    void everyTestCaseOntologyCanBeRead(Path file) {
      var kb = KnowledgeBase.from(TestCases.load(file));
      assertThat(kb.defaults().size() + kb.strictAxioms().size() + kb.assertions().size())
          .isPositive();
    }
  }

  @Test
  void theOrderOfTheDefaultsPlaysNoPartInEquality() {
    var ab = new Default(A, B);
    var bc = new Default(B, C);
    assertThat(KnowledgeBase.of(Set.of(), List.of(ab, bc), Set.of()))
        .isEqualTo(KnowledgeBase.of(Set.of(), List.of(bc, ab), Set.of()));
  }

  @Nested
  class Warnings {

    @Test
    void aCleanOntologyHasNoWarnings() {
      var ontology =
          ontology(
              """
              SubClassOf(:A :B)
              SubClassOf(Annotation(dip:defeasible "true") :B :C)
              ClassAssertion(:A :a)
              AnnotationAssertion(rdfs:label :A "A")
              """);
      assertThat(KnowledgeBase.warnings(ontology)).isEmpty();
    }

    @Test
    void aDefeasibleValueThatIsNeitherTrueNorFalseIsReported() {
      var ontology =
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "yes") :A :B)
              SubClassOf(Annotation(dip:defeasible "false") :B :C)
              """);
      assertThat(KnowledgeBase.warnings(ontology))
          .singleElement(InstanceOfAssertFactories.STRING)
          .contains("\"yes\"")
          .contains("read as strict");
      assertThat(KnowledgeBase.from(ontology).defaults()).isEmpty();
    }

    @Test
    void aNameThatTheParserMadeUpIsReported() {
      var ontology = ontology("SubClassOf(:A <http://org.semanticweb.owlapi/error#Error1>)");
      assertThat(KnowledgeBase.warnings(ontology))
          .singleElement(InstanceOfAssertFactories.STRING)
          .contains("error#Error1");
    }

    /// In RDF, `:a :eats :b .` with `:eats` not declared is read as an annotation.
    @Test
    void statementsReadAsAnnotationsForWantOfADeclarationAreReported() {
      var ontology =
          ontology(
              """
              AnnotationAssertion(:eats :a :b)
              AnnotationAssertion(:eats :b :c)
              """);
      assertThat(KnowledgeBase.warnings(ontology))
          .singleElement(InstanceOfAssertFactories.STRING)
          .contains("2 statement(s)")
          .contains("urn:test#eats");
    }

    /// Dublin Core and SKOS properties are often used without a declaration. With a text value
    /// they cannot be a misread role assertion.
    @Test
    void anUndeclaredPropertyWithTextValuesIsNotReported() {
      var ontology =
          ontology(
              """
              AnnotationAssertion(<http://purl.org/dc/elements/1.1/title> :a "A title")
              AnnotationAssertion(<http://www.w3.org/2004/02/skos/core#prefLabel> :a "a"@en)
              """);
      assertThat(KnowledgeBase.warnings(ontology)).isEmpty();
    }

    @Test
    void anUndeclaredPropertyIsReportedForItsStatementsWithAnIndividualAsValueOnly() {
      var ontology =
          ontology(
              """
              AnnotationAssertion(:eats :a :b)
              AnnotationAssertion(:eats :b "fish")
              """);
      assertThat(KnowledgeBase.warnings(ontology))
          .singleElement(InstanceOfAssertFactories.STRING)
          .contains("1 statement(s)")
          .contains("urn:test#eats");
    }

    @Test
    void aDeclaredAnnotationPropertyIsNotReported() {
      var ontology =
          ontology(
              """
              Declaration(AnnotationProperty(:note))
              AnnotationAssertion(:note :a "a note")
              """);
      assertThat(KnowledgeBase.warnings(ontology)).isEmpty();
    }

    @Test
    void constructsBeyondShiqInTheStrictAxiomsOrDefaultsAreReported() {
      var ontology =
          ontology(
              """
              SubClassOf(:A ObjectOneOf(:a))
              SubClassOf(Annotation(dip:defeasible "true") :B ObjectHasSelf(:r))
              SubObjectPropertyOf(ObjectPropertyChain(:r :r) :r)
              """);
      assertThat(KnowledgeBase.warnings(ontology))
          .singleElement(InstanceOfAssertFactories.STRING)
          .contains("Self, nominals, role chains");
    }

    @Test
    void aNominalInAnAssertionIsNotReported() {
      var ontology = ontology("ClassAssertion(ObjectHasValue(:r :b) :a)");
      assertThat(KnowledgeBase.warnings(ontology)).isEmpty();
    }
  }
}
