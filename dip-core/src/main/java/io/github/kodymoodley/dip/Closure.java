package io.github.kodymoodley.dip;

/// The forms of defeasible entailment DIP computes (docs/algorithms.md, Section 6), from weakest
/// to strongest.
///
/// Each closure answers yes to every question the one before it answers yes to, and possibly to
/// more (docs/algorithms.md, Section 6.7). All five agree on strict subsumptions.
public enum Closure {

  /// What holds in every preferential model of the knowledge base (TOCL Definitions 10 and 11).
  /// The weakest closure: a subclass does not inherit the typical properties of its superclass.
  PREFERENTIAL,

  /// Rational closure (TOCL Definition 27): the defaults of the subject's rank and higher apply.
  RATIONAL,

  /// Basic relevant closure (RelC Algorithm 3): the defaults that take part in a conflict with
  /// the subject are dropped rank by rank, from the lowest rank up, until every conflict has lost
  /// a default.
  BASIC_RELEVANT,

  /// Minimal relevant closure (RelC Algorithm 4): like basic relevant closure, but only the
  /// lowest-ranked defaults of each conflict are dropped.
  MINIMAL_RELEVANT,

  /// Lexicographic closure (RelC Definition 7, after Lehmann 1995): the largest sets of defaults
  /// that fit the subject apply, preferring higher ranks.
  LEXICOGRAPHIC
}
