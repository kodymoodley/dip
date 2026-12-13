package io.github.kodymoodley.dip;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.FunctionalSyntaxDocumentFormat;
import org.semanticweb.owlapi.io.FileDocumentSource;
import org.semanticweb.owlapi.io.OWLParserException;
import org.semanticweb.owlapi.io.UnparsableOntologyException;
import org.semanticweb.owlapi.model.AddOntologyAnnotation;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.MissingImportHandlingStrategy;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyLoaderConfiguration;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.OWLOntologyStorageException;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/// Saves a ranking so that it can be used again without ranking the knowledge base again, which
/// is the slow step (docs/ranking-format.md).
///
/// A saved ranking is a small OWL ontology, separate from the user's ontology, which is never
/// changed. It holds each default as a `SubClassOf` axiom marked defeasible, with its rank as
/// the annotation `http://cair.org.za/rank`, a fingerprint of the strict axioms and defaults of
/// the knowledge base it was computed for, and a hash of the ranks. When it is read back, the
/// fingerprint must match, so a ranking is never used for a knowledge base that has changed
/// since, and so must the hash, so a rank changed by hand is noticed.
///
/// Stateless and safe to use from any thread.
public final class SavedRanking {

  /// The annotation property that gives the rank of a default: a non-negative integer, or the
  /// text `infinite`.
  private static final IRI RANK_PROPERTY = IRI.create(KnowledgeBase.DIP_NAMESPACE + "rank");

  /// The ontology annotation property that holds the hash of the ranks, [Fingerprint#ofRanks].
  private static final IRI RANKS_PROPERTY = IRI.create(KnowledgeBase.DIP_NAMESPACE + "ranks");

  /// The ontology annotation property that holds the fingerprint of the knowledge base.
  private static final IRI FINGERPRINT_PROPERTY =
      IRI.create(KnowledgeBase.DIP_NAMESPACE + "fingerprint");

  /// The ontology annotation property that holds the version of the format, [#FORMAT_VERSION].
  private static final IRI FORMAT_PROPERTY =
      IRI.create(KnowledgeBase.DIP_NAMESPACE + "rankingFormat");

  /// The version of the format that this class writes and reads (docs/ranking-format.md).
  private static final String FORMAT_VERSION = "1";

  /// The name of every saved ranking, so that saving the same ranking twice gives the same file.
  private static final IRI ONTOLOGY_NAME =
      IRI.create(KnowledgeBase.DIP_NAMESPACE + "saved-ranking");

  private static final String INFINITE = "infinite";

  /// "line 2, column 12" and similar, as OWLAPI's parsers write where they failed.
  private static final Pattern PLACE =
      Pattern.compile("line\\W{0,2}(\\d+)\\W{1,3}column\\W{0,2}(\\d+)", Pattern.CASE_INSENSITIVE);

  private static final OWLDataFactory DF = Concepts.factory();

  private SavedRanking() {}

  /// The ranking of the knowledge base as a new ontology, in a new ontology manager.
  ///
  /// @param knowledgeBase the knowledge base that was ranked
  /// @param ranking its ranking, for example from [DefeasibleReasoner#ranking]
  /// @return the ontology, which can be saved in any OWL format
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking was computed for a different knowledge base
  public static OWLOntology toOntology(KnowledgeBase knowledgeBase, Ranking ranking) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(ranking, "ranking");
    if (!ranking.isFor(knowledgeBase)) {
      throw new IllegalArgumentException("The ranking was computed for a different knowledge base");
    }
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = 0; i <= ranking.highestRank(); i++) {
      for (Default d : ranking.ranks().get(i)) {
        axioms.add(rankedAxiom(d, DF.getOWLLiteral(i)));
      }
    }
    for (Default d : ranking.infiniteRank()) {
      axioms.add(rankedAxiom(d, DF.getOWLLiteral(INFINITE)));
    }
    OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    OWLOntology ontology = createOntology(manager, axioms);
    manager.applyChange(
        new AddOntologyAnnotation(
            ontology, annotation(FORMAT_PROPERTY, DF.getOWLLiteral(FORMAT_VERSION))));
    manager.applyChange(
        new AddOntologyAnnotation(
            ontology,
            annotation(FINGERPRINT_PROPERTY, DF.getOWLLiteral(Fingerprint.of(knowledgeBase)))));
    manager.applyChange(
        new AddOntologyAnnotation(
            ontology, annotation(RANKS_PROPERTY, DF.getOWLLiteral(Fingerprint.ofRanks(ranking)))));
    return ontology;
  }

  /// Reads a saved ranking of the knowledge base from an ontology made by [#toOntology].
  ///
  /// @param knowledgeBase the knowledge base it must belong to
  /// @param saved the saved ranking
  /// @return the ranking, the same as the one that was saved
  /// @throws NullPointerException if an argument is null
  /// @throws RankingMismatchException if the ranking was saved for a different knowledge base,
  ///     for example because the ontology has changed since, or by a version of DIP that writes
  ///     another version of the format
  /// @throws MalformedRankingException if the ontology is not a saved ranking in this format, or
  ///     its ranks were changed by hand
  public static Ranking fromOntology(KnowledgeBase knowledgeBase, OWLOntology saved)
      throws RankingMismatchException, MalformedRankingException {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(saved, "saved");
    if (saved.importsDeclarations().findAny().isPresent()) {
      throw new MalformedRankingException("A saved ranking imports no other ontology");
    }
    String version = requireOntologyAnnotation(saved, FORMAT_PROPERTY);
    if (!version.equals(FORMAT_VERSION)) {
      throw new RankingMismatchException(
          "The ranking was saved in format version "
              + version
              + ", and this version of DIP reads version "
              + FORMAT_VERSION);
    }
    if (!requireOntologyAnnotation(saved, FINGERPRINT_PROPERTY)
        .equals(Fingerprint.of(knowledgeBase))) {
      throw new RankingMismatchException(
          "The ranking was saved for a different knowledge base: the strict axioms or the"
              + " defaults have changed since");
    }
    Ranking ranking = rankingOf(rankedDefaults(saved), knowledgeBase);
    if (!requireOntologyAnnotation(saved, RANKS_PROPERTY).equals(Fingerprint.ofRanks(ranking))) {
      throw new MalformedRankingException(
          "The ranks in the saved ranking have been changed by hand; rank the knowledge base"
              + " again instead");
    }
    return ranking;
  }

  /// Saves the ranking of the knowledge base to a file in OWL functional syntax, replacing the
  /// file if it exists.
  ///
  /// @param knowledgeBase the knowledge base that was ranked
  /// @param ranking its ranking
  /// @param file the file to write
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking was computed for a different knowledge base
  /// @throws IOException if the file cannot be written
  public static void save(KnowledgeBase knowledgeBase, Ranking ranking, Path file)
      throws IOException {
    Objects.requireNonNull(file, "file");
    OWLOntology ontology = toOntology(knowledgeBase, ranking);
    var format = new FunctionalSyntaxDocumentFormat();
    format.setPrefix("dip:", KnowledgeBase.DIP_NAMESPACE);
    // Written to a new file next to the target and then moved over it, so that a failed write
    // never leaves a broken file in place of a good one.
    try (var temporary = TemporaryFile.nextTo(file)) {
      try (OutputStream out = Files.newOutputStream(temporary.path())) {
        ontology.getOWLOntologyManager().saveOntology(ontology, format, out);
      } catch (OWLOntologyStorageException e) {
        throw new IOException("Cannot write the ranking to " + file + ": " + e.getMessage(), e);
      }
      moveOver(temporary.path(), file);
    }
  }

  /// A new, empty file that is deleted when closed unless it has been moved away. Closing it
  /// with try-with-resources keeps a failure to delete it from hiding the failure that left it
  /// behind.
  private record TemporaryFile(Path path) implements AutoCloseable {

    /// A new file in the same folder as `target`, with the permissions a new file normally gets
    /// there.
    static TemporaryFile nextTo(Path target) throws IOException {
      Path folder = target.toAbsolutePath().getParent();
      if (folder == null) {
        throw new IOException("Cannot write the ranking to " + target + ": it is not a file");
      }
      String name = target.getFileName() + "." + UUID.randomUUID() + ".tmp";
      try {
        return new TemporaryFile(Files.createFile(folder.resolve(name)));
      } catch (FileSystemException e) {
        throw new IOException("Cannot write the ranking to " + target + ": " + reason(e), e);
      }
    }

    @Override
    public void close() throws IOException {
      Files.deleteIfExists(path);
    }
  }

  /// Reads a ranking of the knowledge base from a file written by [#save]. The file must be in
  /// OWL functional syntax; for a saved ranking in another OWL format, load the ontology and use
  /// [#fromOntology].
  ///
  /// @param knowledgeBase the knowledge base it must belong to
  /// @param file the file to read
  /// @return the ranking
  /// @throws NullPointerException if an argument is null
  /// @throws IOException if the file cannot be read or is not an ontology in OWL functional
  ///     syntax
  /// @throws MalformedRankingException if the file is an ontology but not a saved ranking in this
  ///     format, or its ranks were changed by hand
  /// @throws RankingMismatchException if the ranking was saved for a different knowledge base or
  ///     in another version of the format
  public static Ranking load(KnowledgeBase knowledgeBase, Path file)
      throws IOException, RankingMismatchException {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(file, "file");
    if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
      throw new IOException("Cannot read the ranking file " + file + ": " + whyUnreadable(file));
    }
    // A saved ranking imports nothing. Every import is looked for in a file next to this one
    // with a random name, which does not exist, so that nothing is fetched from the network. The
    // missing import is ignored, so that fromOntology rejects the file with a clear message.
    var configuration =
        new OWLOntologyLoaderConfiguration()
            .setMissingImportHandlingStrategy(MissingImportHandlingStrategy.SILENT);
    IRI nowhere =
        IRI.create(file.toAbsolutePath().resolveSibling(UUID.randomUUID() + ".none").toUri());
    OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    manager.getIRIMappers().set(_ -> nowhere);
    OWLOntology saved;
    try {
      // Naming the format stops OWLAPI from trying its other parsers, some of which accept
      // broken text, such as the OBO parser.
      saved =
          manager.loadOntologyFromOntologyDocument(
              new FileDocumentSource(file.toFile(), new FunctionalSyntaxDocumentFormat()),
              configuration);
    } catch (OWLOntologyCreationException e) {
      throw new IOException(
          "Cannot read the ranking in "
              + file
              + ": it is not an ontology in OWL functional syntax"
              + whereParsingFailed(e),
          e);
    }
    return fromOntology(knowledgeBase, saved);
  }

  /// Why the path cannot be read as a file.
  private static String whyUnreadable(Path path) {
    if (Files.notExists(path)) {
      return "it does not exist";
    }
    return Files.isDirectory(path) ? "it is a folder" : "it cannot be read";
  }

  /// ` (line L, column C)` for the place the parser failed, if its messages say where. OWLAPI's
  /// own line and column numbers are often 0, so the messages of the causes are searched.
  private static String whereParsingFailed(OWLOntologyCreationException e) {
    if (e instanceof UnparsableOntologyException unparsable) {
      for (OWLParserException failure : unparsable.getExceptions().values()) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
          Matcher place = PLACE.matcher(Objects.requireNonNullElse(t.getMessage(), ""));
          if (place.find()) {
            return " (line " + place.group(1) + ", column " + place.group(2) + ")";
          }
        }
      }
    }
    return "";
  }

  /// Each default of the saved ranking with its rank.
  private static Map<Default, Rank> rankedDefaults(OWLOntology saved)
      throws MalformedRankingException {
    Map<Default, Rank> ranks = new LinkedHashMap<>();
    for (OWLAxiom axiom : saved.getLogicalAxioms()) {
      if (!(axiom instanceof OWLSubClassOfAxiom subClassOf)) {
        throw new MalformedRankingException(
            "A saved ranking holds only SubClassOf axioms: " + axiom);
      }
      var d = new Default(subClassOf.getSubClass(), subClassOf.getSuperClass());
      if (ranks.put(d, rankOf(axiom)) != null) {
        throw new MalformedRankingException("A saved default appears more than once: " + axiom);
      }
    }
    return ranks;
  }

  /// The rank annotation of a saved default.
  private static Rank rankOf(OWLAxiom axiom) throws MalformedRankingException {
    List<String> values = literals(axiom.annotations(DF.getOWLAnnotationProperty(RANK_PROPERTY)));
    if (values.size() != 1) {
      throw new MalformedRankingException("A saved default must have exactly one rank: " + axiom);
    }
    String value = values.getFirst().strip();
    if (value.equals(INFINITE)) {
      return new Rank.Infinite();
    }
    int rank;
    try {
      rank = Integer.parseInt(value);
    } catch (NumberFormatException e) {
      throw new MalformedRankingException(
          "A rank must be a non-negative integer or \"infinite\": " + axiom, e);
    }
    if (rank < 0) {
      throw new MalformedRankingException("A rank cannot be negative: " + axiom);
    }
    return new Rank.Finite(rank);
  }

  /// The ranking with the saved ranks. The defaults of each rank are in the order of the
  /// knowledge base, as ranking gives them, so the result equals the ranking that was saved.
  private static Ranking rankingOf(Map<Default, Rank> saved, KnowledgeBase kb)
      throws MalformedRankingException {
    if (!saved.keySet().equals(new HashSet<>(kb.defaults()))) {
      throw new MalformedRankingException(
          "The saved ranking does not have the defaults of the knowledge base, although its"
              + " fingerprint matches, so the file has been changed by hand");
    }
    List<List<Default>> ranks = new ArrayList<>();
    List<Default> infiniteRank = new ArrayList<>();
    Set<OWLAxiom> strictAxioms = new LinkedHashSet<>(kb.strictAxioms());
    for (Default d : kb.defaults()) {
      switch (saved.get(d)) {
        case Rank.Finite(int value) -> {
          // Every rank holds at least one default, so no rank reaches the number of defaults.
          // Checked before the ranks are made, so that a large number in a changed file gives
          // an error instead of running out of memory.
          if (value >= kb.defaults().size()) {
            throw new MalformedRankingException(
                "A rank must be lower than the number of defaults, "
                    + kb.defaults().size()
                    + ": rank "
                    + value
                    + " of "
                    + d);
          }
          while (ranks.size() <= value) {
            ranks.add(new ArrayList<>());
          }
          ranks.get(value).add(d);
        }
        case Rank.Infinite() -> {
          infiniteRank.add(d);
          strictAxioms.add(d.asSubClassOf());
        }
        case null -> throw new IllegalStateException("Checked above that every default is saved");
      }
    }
    try {
      return new Ranking(Fingerprint.of(kb), strictAxioms, ranks, infiniteRank);
    } catch (IllegalArgumentException emptyRank) {
      // The Ranking constructor rejects an empty rank, which a file changed by hand could have.
      throw new MalformedRankingException(
          "The saved ranking is not a ranking: " + emptyRank.getMessage(), emptyRank);
    }
  }

  private static OWLAxiom rankedAxiom(Default d, OWLLiteral rank) {
    return DF.getOWLSubClassOfAxiom(
        d.antecedent(),
        d.consequent(),
        Set.of(
            annotation(KnowledgeBase.DEFEASIBLE_PROPERTY, DF.getOWLLiteral(true)),
            annotation(RANK_PROPERTY, rank)));
  }

  private static OWLAnnotation annotation(IRI property, OWLLiteral value) {
    OWLAnnotationProperty annotationProperty = DF.getOWLAnnotationProperty(property);
    return DF.getOWLAnnotation(annotationProperty, value);
  }

  private static String requireOntologyAnnotation(OWLOntology saved, IRI property)
      throws MalformedRankingException {
    List<String> values = literals(saved.annotations(DF.getOWLAnnotationProperty(property)));
    if (values.size() != 1) {
      throw new MalformedRankingException(
          "Not a saved ranking: the ontology must have exactly one annotation " + property);
    }
    return values.getFirst();
  }

  /// The text of each annotation value that is a literal; an empty text for any other value.
  private static List<String> literals(Stream<OWLAnnotation> annotations) {
    return annotations
        .map(a -> a.getValue().asLiteral().map(OWLLiteral::getLiteral).orElse(""))
        .toList();
  }

  /// Moves the file over the target, in one step if the file system can.
  private static void moveOver(Path source, Path target) throws IOException {
    try {
      Files.move(
          source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException _) {
      try {
        Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
      } catch (FileSystemException moveFailure) {
        throw new IOException(
            "Cannot write the ranking to " + target + ": " + reason(moveFailure), moveFailure);
      }
    } catch (FileSystemException e) {
      throw new IOException("Cannot write the ranking to " + target + ": " + reason(e), e);
    }
  }

  /// Why a file operation failed, in words. Java's own messages for these errors give only the
  /// file name.
  private static String reason(FileSystemException e) {
    return switch (e) {
      case NoSuchFileException _ -> "the folder does not exist";
      case AccessDeniedException _ -> "access is denied";
      default -> Objects.requireNonNullElse(e.getReason(), e.getClass().getSimpleName());
    };
  }

  private static OWLOntology createOntology(OWLOntologyManager manager, List<OWLAxiom> axioms) {
    try {
      return manager.createOntology(axioms, ONTOLOGY_NAME);
    } catch (OWLOntologyCreationException e) {
      // A new manager with no ontologies cannot already hold one with the same name.
      throw new IllegalStateException(e);
    }
  }
}
