package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.DefeasibleReasoner;
import io.github.kodymoodley.dip.KnowledgeBase;
import io.github.kodymoodley.dip.MalformedRankingException;
import io.github.kodymoodley.dip.Ranking;
import io.github.kodymoodley.dip.RankingMismatchException;
import io.github.kodymoodley.dip.SavedRanking;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.FunctionalSyntaxDocumentFormat;
import org.semanticweb.owlapi.formats.ManchesterSyntaxDocumentFormat;
import org.semanticweb.owlapi.formats.OBODocumentFormat;
import org.semanticweb.owlapi.formats.OWLXMLDocumentFormat;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.formats.TurtleDocumentFormat;
import org.semanticweb.owlapi.io.OWLParserException;
import org.semanticweb.owlapi.io.StreamDocumentSource;
import org.semanticweb.owlapi.io.UnparsableOntologyException;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDocumentFormat;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyIRIMapper;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.OWLRuntimeException;
import org.semanticweb.owlapi.model.UnloadableImportException;
import org.semanticweb.owlapi.model.parameters.Imports;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/// The ontology file and the saved ranking, which every command takes. picocli sets the fields
/// when it reads the command line.
final class KnowledgeBaseOptions {

  @Parameters(
      index = "0",
      paramLabel = "ONTOLOGY",
      description = "The ontology file, in any format that OWLAPI reads.")
  private Path ontologyFile;

  @Option(
      names = "--ranking",
      paramLabel = "FILE",
      description = {
        "A saved ranking of the ontology. If the file exists and belongs to the ontology, it is"
            + " used instead of ranking again. If it does not exist, or the ontology has changed"
            + " since it was saved, the ontology is ranked and the ranking saved to the file."
            + " Preferential closure still ranks the ontology again for each question.",
        "Without this option, the ontology is ranked on every run."
      })
  private @Nullable Path rankingFile;

  @Option(
      names = "--offline",
      description =
          "Never fetch an import from the network. Without it, an ontology that imports a web"
              + " address is fetched from there, with a time limit of 10 seconds.")
  private boolean offline;

  /// How long to wait for a web server when fetching an import.
  private static final int CONNECTION_TIMEOUT_MILLIS = 10_000;

  /// "line 2, column 12" and similar, as OWLAPI's parsers write where they failed.
  private static final Pattern PLACE =
      Pattern.compile("line\\W{0,2}(\\d+)\\W{1,3}column\\W{0,2}(\\d+)", Pattern.CASE_INSENSITIVE);

  /// The knowledge base of the ontology file, and the syntax for the names of the ontology.
  record Input(KnowledgeBase knowledgeBase, ManchesterSyntax syntax) {}

  /// Reads the ontology file, and writes to `err` a line `warning: ...` for each problem that
  /// [KnowledgeBase#warnings] finds in it.
  ///
  /// When the file name ends in `.ofn`, `.owx`, `.rdf`, `.ttl`, `.omn` or `.obo`, only the parser for
  /// that format is used, so that a mistake in the file is reported with its line and column.
  /// Otherwise OWLAPI tries each of its parsers in turn. Its OBO parser accepts text that is not
  /// an ontology at all, such as a file cut off halfway, so a file that only the OBO parser
  /// reads is refused. So is a file with no axioms.
  ///
  /// @throws IOException if the file or one of its imports cannot be read, if it is not an
  ///     ontology, or if it has no axioms
  /// @throws CommandFailedException if an axiom of a type that cannot be defeasible is marked
  ///     defeasible
  Input read(PrintWriter err) throws IOException {
    if (!Files.isRegularFile(ontologyFile) || !Files.isReadable(ontologyFile)) {
      throw new IOException(
          "Cannot read the ontology file " + ontologyFile + ": " + whyUnreadable(ontologyFile));
    }
    OWLDocumentFormat namedFormat = formatNamedBy(ontologyFile);
    OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    // OWLAPI waits 20 seconds and tries 5 times by default, which can make a run hang for
    // minutes on an address that does not answer.
    manager.setOntologyLoaderConfiguration(
        manager
            .getOntologyLoaderConfiguration()
            .setConnectionTimeout(CONNECTION_TIMEOUT_MILLIS)
            .setRetriesToAttempt(1));
    Set<IRI> refused = new LinkedHashSet<>();
    if (offline) {
      // Every web address is looked for in a file next to the ontology with a random name,
      // which does not exist, so nothing is fetched.
      IRI nowhere =
          IRI.create(
              ontologyFile.toAbsolutePath().resolveSibling(UUID.randomUUID() + ".none").toUri());
      manager
          .getIRIMappers()
          .add(
              (OWLOntologyIRIMapper)
                  iri -> {
                    String scheme = Objects.requireNonNullElse(iri.getScheme(), "");
                    if (scheme.equals("http") || scheme.equals("https")) {
                      refused.add(iri);
                      return nowhere;
                    }
                    return null;
                  });
    }
    OWLOntology ontology;
    // Read from a stream that is closed here: OWLAPI's OBO parser leaves a file it opens itself
    // open. The file's address is still given, so that relative imports are found.
    try (InputStream in = Files.newInputStream(ontologyFile)) {
      IRI address = IRI.create(ontologyFile.toUri());
      ontology =
          manager.loadOntologyFromOntologyDocument(
              namedFormat == null
                  ? new StreamDocumentSource(in, address)
                  : new StreamDocumentSource(in, address, namedFormat, null));
    } catch (UnloadableImportException e) {
      IRI imported = e.getImportsDeclaration().getIRI();
      if (refused.contains(imported)) {
        throw new IOException(
            ontologyFile
                + " imports "
                + imported
                + ", which --offline does not let DIP fetch from the network. Save it as a file"
                + " next to the ontology and import that, or leave out --offline.",
            e);
      }
      throw new IOException(
          "Cannot load "
              + imported
              + ", which "
              + ontologyFile
              + " imports. Check that it exists and, if it is a web address, that you are"
              + " online.",
          e);
    } catch (OWLOntologyCreationException e) {
      throw new IOException(cannotParse(namedFormat, e), e);
    } catch (OWLRuntimeException | IllegalArgumentException e) {
      // Some parsers fail with an unchecked exception, for example the RDF/JSON parser on any
      // JSON object, and OWLAPI on an import with a relative address.
      throw new IOException(
          "Cannot read the ontology in "
              + ontologyFile
              + ": "
              + Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName()),
          e);
    }
    boolean readAsObo = manager.getOntologyFormat(ontology) instanceof OBODocumentFormat;
    if (readAsObo && !(namedFormat instanceof OBODocumentFormat)) {
      throw new IOException(
          "Cannot read the ontology in "
              + ontologyFile
              + ": only the OBO parser accepts it, but the file name does not end in .obo."
              + " Check that the file is complete.");
    }
    if (ontology.getAxiomCount(Imports.INCLUDED) == 0) {
      throw new IOException("The ontology in " + ontologyFile + " has no axioms");
    }
    KnowledgeBase knowledgeBase;
    try {
      knowledgeBase = KnowledgeBase.from(ontology);
    } catch (IllegalArgumentException e) {
      // Thrown when an axiom of a type that cannot be defeasible is marked defeasible.
      throw new CommandFailedException(
          Objects.requireNonNullElse(e.getMessage(), "The ontology cannot be read"), e);
    }
    for (String warning : KnowledgeBase.warnings(ontology)) {
      err.println("warning: " + warning);
    }
    return new Input(knowledgeBase, new ManchesterSyntax(ontology));
  }

  /// The format that the file name names, by its extension, or null if it names none, or one
  /// that is used for several formats, such as `.owl`.
  private static @Nullable OWLDocumentFormat formatNamedBy(Path file) {
    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
    String extension = name.substring(name.lastIndexOf('.') + 1);
    return switch (extension) {
      case "ofn" -> new FunctionalSyntaxDocumentFormat();
      case "owx" -> new OWLXMLDocumentFormat();
      case "rdf" -> new RDFXMLDocumentFormat();
      case "ttl" -> new TurtleDocumentFormat();
      case "omn" -> new ManchesterSyntaxDocumentFormat();
      case "obo" -> new OBODocumentFormat();
      default -> null;
    };
  }

  /// Why the file cannot be parsed, with the place where the parser failed if it says.
  private String cannotParse(
      @Nullable OWLDocumentFormat namedFormat, OWLOntologyCreationException e) {
    String where = "";
    if (e instanceof UnparsableOntologyException unparsable) {
      // OWLAPI's own line and column numbers are often 0, so the messages are searched.
      for (OWLParserException failure : unparsable.getExceptions().values()) {
        for (Throwable t = failure; t != null && where.isEmpty(); t = t.getCause()) {
          Matcher place = PLACE.matcher(Objects.requireNonNullElse(t.getMessage(), ""));
          if (place.find()) {
            where = " (line " + place.group(1) + ", column " + place.group(2) + ")";
          }
        }
      }
    }
    if (namedFormat == null) {
      return "Cannot read the ontology in " + ontologyFile + ": no OWL parser accepts it" + where;
    }
    return "Cannot read the ontology in "
        + ontologyFile
        + " as "
        + namedFormat.getKey()
        + ", which its file name suggests"
        + where;
  }

  /// Why the path cannot be read as a file.
  private static String whyUnreadable(Path path) {
    if (Files.notExists(path)) {
      return "it does not exist";
    }
    return Files.isDirectory(path) ? "it is a folder" : "it cannot be read";
  }

  /// A reasoner for the knowledge base, with the saved ranking if there is one that belongs to
  /// it. Otherwise the knowledge base is ranked and, if `--ranking` was given, the ranking is
  /// saved. Notes about the ranking file go to `err`.
  ///
  /// A file that is not a saved ranking is never written over: it may be something else that
  /// was given by mistake, such as the ontology itself.
  ///
  /// @throws IOException if the ranking file cannot be read or written
  /// @throws CommandFailedException if the ranking file is not a saved ranking
  DefeasibleReasoner openReasoner(KnowledgeBase knowledgeBase, PrintWriter err) throws IOException {
    Path file = rankingFile;
    if (file == null) {
      return DefeasibleReasoner.of(knowledgeBase);
    }
    if (Files.exists(file)) {
      try {
        return DefeasibleReasoner.builder(knowledgeBase)
            .ranking(loadRanking(file, knowledgeBase))
            .build();
      } catch (RankingMismatchException e) {
        err.println(
            "note: not using the ranking in " + file + ": " + e.getMessage() + ". Ranking again.");
      }
    }
    return rankAndSave(knowledgeBase, file, err);
  }

  /// Like [#openReasoner], for questions: stops with a clear message when the ontology is
  /// inconsistent, since every question would then hold.
  ///
  /// @throws IOException if the ranking file cannot be read or written
  /// @throws CommandFailedException if the ranking file is not a saved ranking, or if the
  ///     knowledge base is inconsistent
  DefeasibleReasoner openConsistentReasoner(KnowledgeBase knowledgeBase, PrintWriter err)
      throws IOException {
    var reasoner = openReasoner(knowledgeBase, err);
    if (!reasoner.isConsistent()) {
      reasoner.close();
      throw new CommandFailedException(
          "The ontology is inconsistent, so every question would hold."
              + " Run 'dip rank' on it to see its ranking.");
    }
    return reasoner;
  }

  /// The saved ranking in the file.
  ///
  /// @throws CommandFailedException if the file is not a saved ranking; it is then left as it is
  private static Ranking loadRanking(Path file, KnowledgeBase knowledgeBase)
      throws IOException, RankingMismatchException {
    try {
      return SavedRanking.load(knowledgeBase, file);
    } catch (MalformedRankingException e) {
      throw new CommandFailedException(
          file + " is not a saved ranking, so it was left unchanged: " + e.getMessage(), e);
    }
  }

  private static DefeasibleReasoner rankAndSave(
      KnowledgeBase knowledgeBase, Path file, PrintWriter err) throws IOException {
    var reasoner = DefeasibleReasoner.of(knowledgeBase);
    // The reasoner is closed on every way out except a normal return, which hands it over.
    boolean handedOver = false;
    try {
      SavedRanking.save(knowledgeBase, reasoner.ranking(), file);
      err.println("note: saved the ranking to " + file);
      handedOver = true;
      return reasoner;
    } finally {
      if (!handedOver) {
        reasoner.close();
      }
    }
  }
}
