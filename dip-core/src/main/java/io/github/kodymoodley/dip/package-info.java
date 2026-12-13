/// Defeasible reasoning for OWL ontologies: the ranking of defaults, the preferential, rational,
/// relevant and lexicographic closures, and what follows about individuals. Start with
/// [DefeasibleReasoner].
///
/// What each part computes is specified in
/// [the specification](https://kodymoodley.github.io/dip/docs/algorithms.html), which the doc
/// comments cite as `docs/algorithms.md` with a section number. Nothing in this package accepts
/// or returns `null` unless it is marked `@Nullable`.
@NullMarked
package io.github.kodymoodley.dip;

import org.jspecify.annotations.NullMarked;
