package io.github.kodymoodley.dip.reference;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/// Where the test cases are, and how they name the closures, for the tests of every module.
///
/// Stateless and safe to use from any thread.
public final class TestCaseFolder {

  private TestCaseFolder() {}

  /// The nearest `test-cases` folder in the working directory or one of its parents. Maven runs
  /// tests in the module folder and an IDE may run them in the repository folder; both find it.
  ///
  /// @throws IllegalStateException if there is no such folder
  public static Path find() {
    for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
      if (Files.isDirectory(dir.resolve("test-cases"))) {
        return dir.resolve("test-cases");
      }
    }
    throw new IllegalStateException("No test-cases folder in the working directory or above it");
  }

  /// The name the test cases give a closure, from the name of its constant in the library's
  /// `Closure` enum: `BASIC_RELEVANT` becomes `basicRelevant`.
  public static String closureName(String constantName) {
    StringBuilder name = new StringBuilder();
    boolean wordStarts = false;
    for (char c : constantName.toLowerCase(Locale.ROOT).toCharArray()) {
      if (c == '_') {
        wordStarts = true;
      } else {
        name.append(wordStarts ? Character.toUpperCase(c) : c);
        wordStarts = false;
      }
    }
    return name.toString();
  }
}
