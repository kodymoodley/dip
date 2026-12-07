package io.github.kodymoodley.dip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.kodymoodley.dip.reference.ManchesterParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;

/// Reads the shared test cases in `test-cases/`: an ontology and a JSON file of expected answers
/// for each case (test-cases/README.md).
final class TestCases {

  /// The folder of test cases: the nearest `test-cases` folder in the working directory or one
  /// of its parents. Maven runs tests in the module folder and an IDE may run them in the
  /// repository folder; both find it.
  static final Path FOLDER = findFolder();

  /// One test case.
  ///
  /// @param id the case's name
  /// @param expected the expected answers, as written in the JSON file
  /// @param ontology the case's ontology
  /// @param parser reads the Manchester syntax in `expected` against the ontology's names
  record TestCase(String id, JsonNode expected, OWLOntology ontology, ManchesterParser parser) {

    /// The id, so that JUnit names each parameterized run after its case.
    @Override
    public String toString() {
      return id;
    }
  }

  /// The closures that answer questions about individuals: all but preferential closure.
  static final List<Closure> CLOSURES_FOR_INDIVIDUALS =
      List.of(
          Closure.RATIONAL,
          Closure.BASIC_RELEVANT,
          Closure.MINIMAL_RELEVANT,
          Closure.LEXICOGRAPHIC);

  private TestCases() {}

  /// The name a closure has in the test cases and in the reference reasoner.
  static String nameOf(Closure closure) {
    return switch (closure) {
      case PREFERENTIAL -> "preferential";
      case RATIONAL -> "rational";
      case BASIC_RELEVANT -> "basicRelevant";
      case MINIMAL_RELEVANT -> "minimalRelevant";
      case LEXICOGRAPHIC -> "lexicographic";
    };
  }

  /// Every case, in the order of the file names.
  static Stream<TestCase> all() {
    return files(".json").stream().map(TestCases::read);
  }

  /// Every ontology file, in the order of the file names.
  static Stream<Path> ontologyFiles() {
    return files(".ofn").stream();
  }

  /// Loads an ontology file into a new manager.
  static OWLOntology load(Path ontologyFile) {
    try {
      return OWLManager.createOWLOntologyManager()
          .loadOntologyFromOntologyDocument(ontologyFile.toFile());
    } catch (OWLOntologyCreationException e) {
      throw new IllegalStateException("Cannot load " + ontologyFile, e);
    }
  }

  /// The defaults as strict subclass axioms `C ⊑ D`, for comparing them with expected answers.
  static Set<OWLAxiom> asAxioms(Collection<Default> defaults) {
    Set<OWLAxiom> result = new HashSet<>();
    for (Default d : defaults) {
      result.add(d.asSubClassOf());
    }
    return result;
  }

  private static Path findFolder() {
    for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
      if (Files.isDirectory(dir.resolve("test-cases"))) {
        return dir.resolve("test-cases");
      }
    }
    throw new IllegalStateException("No test-cases folder in the working directory or above it");
  }

  private static TestCase read(Path jsonFile) {
    JsonNode expected;
    try {
      expected = new ObjectMapper().readTree(jsonFile.toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    OWLOntology ontology = load(FOLDER.resolve(expected.get("ontology").asText()));
    return new TestCase(
        expected.get("id").asText(), expected, ontology, new ManchesterParser(ontology));
  }

  private static List<Path> files(String extension) {
    try (Stream<Path> files = Files.list(FOLDER)) {
      return files.filter(f -> f.toString().endsWith(extension)).sorted().toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
