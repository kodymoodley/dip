# Saved rankings: file format, version 1

Ranking a knowledge base takes many classical checks (docs/algorithms.md, Section 4). A ranking depends only on the strict axioms and the defaults, so it can be saved and used again until either of them changes. `SavedRanking` in `dip-core` writes and reads this format.

The user's ontology is never changed. A saved ranking is a separate, small OWL ontology. `SavedRanking.save` writes it in OWL functional syntax, to a new file that then replaces the old one, so a failed write never leaves a broken file. `SavedRanking.load` reads only that syntax, because some of OWLAPI's other parsers accept broken text. Any OWL format can hold the ontology: load it yourself and pass it to `SavedRanking.fromOntology`.

## Contents

The ontology is named `<http://cair.org.za/saved-ranking>`, so that saving the same ranking twice gives the same file. It imports nothing, and holds:

- the ontology annotation `<http://cair.org.za/rankingFormat>` with the literal `"1"`;
- the ontology annotation `<http://cair.org.za/fingerprint>` with the fingerprint of the knowledge base (below);
- the ontology annotation `<http://cair.org.za/ranks>` with a hash of the ranks (below);
- for each default `C ⊑~ D` of the knowledge base, the axiom `SubClassOf(C D)` with two annotations:
  - `<http://cair.org.za/defeasible>` with `"true"^^xsd:boolean`, so the axiom reads as a default in DIP and Protégé;
  - `<http://cair.org.za/rank>` with the rank: an `xsd:integer` from 0 up, or the text `"infinite"`.

Defaults that come from a defeasible `DisjointClasses` or `EquivalentClasses` axiom are saved in their `SubClassOf` form (docs/algorithms.md, Section 2). The strict axioms are not saved. The strict axioms T* of the ranking are those of the knowledge base together with `C ⊑ D` for each default of infinite rank, so they are rebuilt on reading.

Example:

```
Prefix(dip:=<http://cair.org.za/>)

Ontology(<http://cair.org.za/saved-ranking>
Annotation(dip:fingerprint "sha256:3f9a…")
Annotation(dip:ranks "sha256:7c21…")
Annotation(dip:rankingFormat "1")
SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) Annotation(dip:rank "0"^^xsd:integer) <http://example.org/birds#Bird> <http://example.org/birds#Flies>)
SubClassOf(Annotation(dip:defeasible "true"^^xsd:boolean) Annotation(dip:rank "1"^^xsd:integer) <http://example.org/birds#Penguin> ObjectComplementOf(<http://example.org/birds#Flies>))
)
```

## Fingerprint

The fingerprint is `sha256:` followed by the SHA-256 hash, in lowercase hexadecimal, of a text made as follows:

1. For each strict axiom X of the knowledge base, without its annotations, the line `strict X`.
2. For each default `C ⊑~ D`, the line `default SubClassOf(C D)`.
3. Each axiom is written with OWLAPI's `SimpleRenderer`, which uses full IRIs except for the standard `owl:`, `rdf:`, `rdfs:`, `xsd:` and `xml:` names, and escapes quotes inside literals. In the result, each line break is written `\n`, each carriage return `\r` and each backslash `\\`, so that every axiom stays on one line.
4. The lines are sorted and joined with a line break (`\n`), with no line break at the end, and encoded in UTF-8.

So the fingerprint does not depend on the order of the axioms, on annotations, on declarations or on the assertions, none of which change the ranking. A strict axiom and a default with the same classes give different lines.

## Hash of the ranks

The hash of the ranks is `sha256:` followed by the SHA-256 hash, in the same way as the fingerprint, of the lines `R SubClassOf(C D)` for each default `C ⊑~ D`, where R is its rank or `infinite`, sorted and joined. It lets reading notice a rank changed by hand. It protects against mistakes, not against someone who changes the ranks on purpose and works out a new hash.

## Reading

`SavedRanking.load` and `SavedRanking.fromOntology` read a saved ranking for a given knowledge base:

- If the fingerprint differs from that of the knowledge base, they throw `RankingMismatchException`. The knowledge base has changed since the ranking was saved, so it must be ranked again. A saved ranking is never used for a different knowledge base.
- If the format version is not `1`, they also throw `RankingMismatchException`: the ranking was saved by a version of DIP that writes another version of the format, so the knowledge base must be ranked again.
- `SavedRanking.load` never fetches an import, from the network or anywhere else, and `fromOntology` rejects a saved ranking that declares any.
- If the ontology is not a saved ranking in this format, they throw `MalformedRankingException`, which is an `IOException`. This happens when it imports another ontology, when an annotation is missing or appears twice, when a rank is not a non-negative integer or `infinite`, when an axiom is not a `SubClassOf` axiom, when a default appears twice, when the defaults differ from those of the knowledge base, when a rank is not lower than the number of defaults, when a rank between 0 and the highest rank has no defaults, or when the hash of the ranks does not match, because a rank was changed by hand. A caller should then leave the file alone: it may be something other than a saved ranking.

The ranking read back equals the one that was saved, with the defaults of each rank in the order of the knowledge base.

Do not edit a saved ranking; rank the knowledge base again instead.

A new version of the format, if one is ever needed, gets a new number in `rankingFormat`.
