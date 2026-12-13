package io.github.kodymoodley.dip;

/// Whether to use the speed-ups that can be switched off: clusters of individuals and the
/// single-extension shortcut (docs/algorithms.md, Section 8). Neither changes an answer; tests
/// switch them off to check that.
enum Speedups {
  ON,
  OFF
}
