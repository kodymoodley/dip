package io.github.kodymoodley.dip.cli;

import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;

/// A writer for the program's output that ends every line with `\n`, on every operating system,
/// so that the output of a run is the same byte for byte everywhere. It writes in the character
/// set of the stream it wraps, and flushes after each line.
///
/// Safe to use from several threads, as [PrintWriter] is.
final class UnixLinesWriter extends PrintWriter {

  private final PrintStream stream;

  UnixLinesWriter(PrintStream stream) {
    super(new OutputStreamWriter(stream, stream.charset()), true);
    this.stream = stream;
  }

  /// Whether writing has failed, here or in the stream: a [PrintStream], such as `System.out`,
  /// swallows its own write errors and only remembers them.
  @Override
  public boolean checkError() {
    boolean failedHere = super.checkError();
    return stream.checkError() || failedHere;
  }

  @Override
  public void println() {
    synchronized (lock) {
      write('\n');
      flush();
    }
  }
}
