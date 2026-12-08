package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import org.junit.jupiter.api.Test;

class TableTest {

  @Test
  void eachColumnIsAsWideAsItsWidestCellAndRowsHaveNoTrailingSpaces() {
    var text = new StringWriter();
    Table.print(
        new PrintWriter(text, true),
        List.of(
            List.of("", "every", "some"), List.of("a", "yes", "no"), List.of("longer", "no", "")));
    assertThat(text.toString().replace("\r\n", "\n"))
        .isEqualTo("          every  some\n  a       yes    no\n  longer  no\n");
  }

  @Test
  void rowsWithDifferentNumbersOfCellsAreRejected() {
    var out = new PrintWriter(new StringWriter(), true);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Table.print(out, List.of(List.of("a", "b"), List.of("c"))));
  }
}
