package io.github.kodymoodley.dip.cli;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.expression.OWLEntityChecker;
import org.semanticweb.owlapi.manchestersyntax.parser.ManchesterOWLSyntax;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLDatatype;
import org.semanticweb.owlapi.model.OWLDocumentFormat;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.util.DefaultPrefixManager;
import org.semanticweb.owlapi.util.ShortFormProvider;
import org.semanticweb.owlapi.util.SimpleShortFormProvider;
import org.semanticweb.owlapi.vocab.OWL2Datatype;

/// The names of the entities of one ontology and its imports, as the command line reads and
/// writes them. An entity can be written three ways:
///
/// - its short name, such as `Bird`, the last part of its IRI, when no other entity of the same
///   kind has that short name and the short name can be read back in Manchester syntax;
/// - a prefixed name, such as `a:Bird`, with a prefix that the ontology file declares;
/// - its full IRI in angle brackets, such as `<http://example.org/a#Bird>`.
///
/// Names are written in the first of these forms that is unambiguous, so the output can be read
/// back. A short name that more than one entity of the same kind has is refused, with a message
/// that lists how to write each of them.
///
/// Not thread-safe, because OWLAPI's parser, which uses it, is not.
final class Names implements OWLEntityChecker, ShortFormProvider {

  private static final Pattern READABLE = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_.\\-]*");

  private final SimpleShortFormProvider simple = new SimpleShortFormProvider();
  private final OWLDataFactory df;
  private final Set<OWLEntity> entities = new HashSet<>();
  private final Map<String, Set<OWLEntity>> byShortName = new HashMap<>();
  private final DefaultPrefixManager prefixes = new DefaultPrefixManager();

  /// The names of the entities in the ontology and its imports, and of `owl:Thing` and
  /// `owl:Nothing`, with the prefixes declared in the ontology file and its imports.
  Names(OWLOntology ontology) {
    df = ontology.getOWLOntologyManager().getOWLDataFactory();
    for (OWLOntology o : ontology.importsClosure().toList()) {
      for (OWLEntity entity : o.signature().toList()) {
        add(entity);
      }
      addPrefixes(o.getOWLOntologyManager().getOntologyFormat(o));
    }
    add(df.getOWLThing());
    add(df.getOWLNothing());
  }

  @Override
  public @Nullable OWLClass getOWLClass(String name) {
    return find(name, EntityType.CLASS);
  }

  @Override
  public @Nullable OWLObjectProperty getOWLObjectProperty(String name) {
    return find(name, EntityType.OBJECT_PROPERTY);
  }

  @Override
  public @Nullable OWLDataProperty getOWLDataProperty(String name) {
    return find(name, EntityType.DATA_PROPERTY);
  }

  @Override
  public @Nullable OWLNamedIndividual getOWLIndividual(String name) {
    return find(name, EntityType.NAMED_INDIVIDUAL);
  }

  @Override
  public @Nullable OWLDatatype getOWLDatatype(String name) {
    return find(name, EntityType.DATATYPE);
  }

  @Override
  public @Nullable OWLAnnotationProperty getOWLAnnotationProperty(String name) {
    return find(name, EntityType.ANNOTATION_PROPERTY);
  }

  /// How the entity is written: its short name, a prefixed name or its full IRI, whichever comes
  /// first and is unambiguous.
  @Override
  public String getShortForm(OWLEntity entity) {
    String shortName = simple.getShortForm(entity);
    boolean unique =
        ofKind(byShortName.getOrDefault(shortName, Set.of()), entity.getEntityType()).size() <= 1;
    if (unique && canBeRead(shortName)) {
      return shortName;
    }
    String prefixed = prefixes.getPrefixIRI(entity.getIRI());
    return prefixed != null ? prefixed : "<" + entity.getIRI() + ">";
  }

  /// The entity of the given kind with this name, or null if there is none.
  ///
  /// @throws CommandFailedException if the name is a short name that more than one entity of
  ///     this kind has
  private <T extends OWLEntity> @Nullable T find(String name, EntityType<T> kind) {
    if (name.startsWith("<") && name.endsWith(">")) {
      return known(df.getOWLEntity(kind, IRI.create(name.substring(1, name.length() - 1))));
    }
    int colon = name.indexOf(':');
    if (colon >= 0 && prefixes.containsPrefixMapping(name.substring(0, colon + 1))) {
      return known(df.getOWLEntity(kind, prefixes.getIRI(name)));
    }
    Set<OWLEntity> matches = ofKind(byShortName.getOrDefault(name, Set.of()), kind);
    if (matches.size() > 1) {
      throw new CommandFailedException(
          "The name "
              + name
              + " belongs to more than one "
              + kind.getPrintName().toLowerCase(Locale.ROOT)
              + ": "
              + matches.stream().map(this::getShortForm).sorted().collect(Collectors.joining(", "))
              + ". Write one of these instead.");
    }
    return matches.isEmpty() ? null : df.getOWLEntity(kind, matches.iterator().next().getIRI());
  }

  /// Whether the short name can be read back as a name in Manchester syntax: letters, digits,
  /// `_`, `-` and `.`, starting with a letter or `_`, and not a keyword such as `and` or `some`.
  /// A short name such as `Wing_(bird)` or `1` cannot, and is written another way.
  private static boolean canBeRead(String shortName) {
    return READABLE.matcher(shortName).matches() && ManchesterOWLSyntax.parse(shortName) == null;
  }

  /// The entity if it is in the ontology or built into OWL, otherwise null.
  private <T extends OWLEntity> @Nullable T known(T entity) {
    boolean builtIn = entity.isBuiltIn() || OWL2Datatype.isBuiltIn(entity.getIRI());
    return entities.contains(entity) || builtIn ? entity : null;
  }

  private static Set<OWLEntity> ofKind(Set<OWLEntity> candidates, EntityType<?> kind) {
    return candidates.stream()
        .filter(e -> e.getEntityType().equals(kind))
        .collect(Collectors.toSet());
  }

  private void add(OWLEntity entity) {
    entities.add(entity);
    byShortName.computeIfAbsent(simple.getShortForm(entity), _ -> new HashSet<>()).add(entity);
  }

  /// Adds the prefixes that the format declares, keeping any prefix already added, so that the
  /// ontology's own prefixes win over those of its imports.
  private void addPrefixes(@Nullable OWLDocumentFormat format) {
    if (format == null || !format.isPrefixOWLDocumentFormat()) {
      return;
    }
    for (Map.Entry<String, String> prefix :
        format.asPrefixOWLDocumentFormat().getPrefixName2PrefixMap().entrySet()) {
      if (!prefixes.containsPrefixMapping(prefix.getKey())) {
        prefixes.setPrefix(prefix.getKey(), prefix.getValue());
      }
    }
  }
}
