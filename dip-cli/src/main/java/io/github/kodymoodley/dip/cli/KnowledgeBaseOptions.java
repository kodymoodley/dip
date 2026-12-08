package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.DefeasibleReasoner;
import io.github.kodymoodley.dip.KnowledgeBase;
import io.github.kodymoodley.dip.Ranking;
import io.github.kodymoodley.dip.RankingMismatchException;
import io.github.kodymoodley.dip.SavedRanking;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.OBODocumentFormat;
import org.semanticweb.owlapi.io.StreamDocumentSource;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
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
            + " since it was saved, the ontology is ranked and the ranking saved to the file.",
        "Without this option, the ontology is ranked on every run."
      })
  private @Nullable Path rankingFile;

  /// An ontology read from the file, its knowledge base, and the syntax for its names.
  record Input(KnowledgeBase knowledgeBase, ManchesterSyntax syntax) {}

  /// Reads the ontology file.
  ///
  /// OWLAPI tries each of its parsers in turn, and its OBO parser accepts text that is not an
  /// ontology at all, such as a file cut off halfway. So a file that only the OBO parser reads
  /// is refused unless its name ends in `.obo`, and so is a file with no axioms.
  ///
  /// @throws IOException if the file cannot be read, is not an ontology, or has no axioms
  /// @throws IllegalArgumentException if an axiom of a type that cannot be defeasible is marked
  ///     defeasible
  Input read() throws IOException {
    if (!Files.isRegularFile(ontologyFile) || !Files.isReadable(ontologyFile)) {
      throw new IOException("Cannot read the ontology file " + ontologyFile);
    }
    OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    OWLOntology ontology;
    // Read from a stream that is closed here: OWLAPI's OBO parser leaves a file it opens itself
    // open. The file's address is still given, so that relative imports are found.
    try (InputStream in = Files.newInputStream(ontologyFile)) {
      ontology =
          manager.loadOntologyFromOntologyDocument(
              new StreamDocumentSource(in, IRI.create(ontologyFile.toUri())));
    } catch (OWLOntologyCreationException e) {
      throw new IOException(
          "Cannot read the ontology in " + ontologyFile + ": no OWL parser accepts it", e);
    }
    boolean readAsObo = manager.getOntologyFormat(ontology) instanceof OBODocumentFormat;
    if (readAsObo && !ontologyFile.toString().toLowerCase(Locale.ROOT).endsWith(".obo")) {
      throw new IOException(
          "Cannot read the ontology in "
              + ontologyFile
              + ": only the OBO parser accepts it, but the file name does not end in .obo."
              + " Check that the file is complete.");
    }
    if (ontology.getAxiomCount(Imports.INCLUDED) == 0) {
      throw new IOException("The ontology in " + ontologyFile + " has no axioms");
    }
    return new Input(KnowledgeBase.from(ontology), new ManchesterSyntax(ontology));
  }

  /// A reasoner for the knowledge base, with the saved ranking if there is one that belongs to
  /// it. Otherwise the knowledge base is ranked and, if `--ranking` was given, the ranking is
  /// saved. Notes about the ranking file go to `err`.
  ///
  /// A file that is not a saved ranking is never written over: it may be something else that
  /// was given by mistake, such as the ontology itself.
  ///
  /// @throws IOException if the ranking file cannot be read or written
  /// @throws IllegalArgumentException if the ranking file is not a saved ranking
  DefeasibleReasoner openReasoner(KnowledgeBase knowledgeBase, PrintWriter err) throws IOException {
    Path file = rankingFile;
    if (file == null) {
      return DefeasibleReasoner.of(knowledgeBase);
    }
    if (Files.exists(file)) {
      try {
        return DefeasibleReasoner.of(knowledgeBase, loadRanking(file, knowledgeBase));
      } catch (RankingMismatchException e) {
        err.println(
            "note: the ontology has changed since the ranking in "
                + file
                + " was saved; ranking it again");
      }
    }
    return rankAndSave(knowledgeBase, file, err);
  }

  /// Like [#openReasoner], for questions: stops with a clear message when the ontology is
  /// inconsistent, since every question would then hold.
  ///
  /// @throws IOException if the ranking file cannot be read or written
  /// @throws IllegalArgumentException if the ranking file is not a saved ranking
  /// @throws IllegalStateException if the knowledge base is inconsistent
  DefeasibleReasoner openConsistentReasoner(KnowledgeBase knowledgeBase, PrintWriter err)
      throws IOException {
    var reasoner = openReasoner(knowledgeBase, err);
    if (!reasoner.isConsistent()) {
      reasoner.close();
      throw new IllegalStateException(
          "The ontology is inconsistent, so every question would hold."
              + " Run 'dip rank' on it to see its ranking.");
    }
    return reasoner;
  }

  /// The saved ranking in the file.
  ///
  /// @throws IllegalArgumentException if the file is not a saved ranking; it is then left as it
  ///     is
  private static Ranking loadRanking(Path file, KnowledgeBase knowledgeBase)
      throws IOException, RankingMismatchException {
    try {
      return SavedRanking.load(file, knowledgeBase);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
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
