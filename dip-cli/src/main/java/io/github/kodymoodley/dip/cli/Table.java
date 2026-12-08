package io.github.kodymoodley.dip.cli;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/// Prints rows of text as columns, each row indented by two spaces and each column as wide as
/// its widest cell.
///
/// Stateless and safe to use from any thread.
final class Table {

  private Table() {}

  /// Prints the rows, which all have the same number of cells.
  ///
  /// @throws IllegalArgumentException if the rows have different numbers of cells
  static void print(PrintWriter out, List<List<String>> rows) {
    if (rows.stream().map(List::size).distinct().count() > 1) {
      throw new IllegalArgumentException("Rows with different numbers of cells: " + rows);
    }
    List<Integer> widths = new ArrayList<>();
    for (List<String> row : rows) {
      for (int i = 0; i < row.size(); i++) {
        if (i == widths.size()) {
          widths.add(0);
        }
        widths.set(i, Math.max(widths.get(i), row.get(i).length()));
      }
    }
    for (List<String> row : rows) {
      var line = new StringBuilder("  ");
      for (int i = 0; i < row.size(); i++) {
        line.append(row.get(i));
        if (i < row.size() - 1) {
          line.append(" ".repeat(widths.get(i) - row.get(i).length() + 2));
        }
      }
      out.println(line.toString().stripTrailing());
    }
  }

  /// `yes` or `no`.
  static String yesOrNo(boolean answer) {
    return answer ? "yes" : "no";
  }
}
