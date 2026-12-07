package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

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
        List.of(List.of("", "every", "some"), List.of("a", "yes"), List.of("longer", "no", "no")));
    assertThat(text.toString().replace("\r\n", "\n"))
        .isEqualTo("          every  some\n  a       yes\n  longer  no     no\n");
  }
}
