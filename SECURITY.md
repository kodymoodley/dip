# Security

## Reporting a problem

Please report a security problem privately, not in a public issue. On GitHub, open the
repository's **Security** tab and choose **Report a vulnerability**. Say what you did, what
happened, and which version of DIP you used. A file that shows the problem helps most.

You will get an answer within two weeks. A fix is released as a new version and described in
[CHANGELOG.md](CHANGELOG.md) and in a GitHub security advisory.

A wrong answer from the reasoner is not a security problem. Please report it in a public issue
instead, as [CONTRIBUTING.md](CONTRIBUTING.md) describes.

## Supported versions

Only the latest release gets fixes.

## Reading ontologies from others

DIP reads ontology files with OWLAPI. When you read a file you did not write, keep in mind:

- **Imports are fetched from the web.** An ontology can import other ontologies by address, and
  OWLAPI fetches them. Use `--offline` with the command-line tool to refuse every import from
  the web. A saved ranking never fetches its imports.
- **Reasoning can take very long.** Some small ontologies take hours or more. Use `--timeout`
  with the command-line tool, or interrupt the thread that calls the library.
- **Deeply nested class expressions use a lot of stack.** The command-line tool stops with an
  error message when the stack runs out; `java -Xss64m -jar dip.jar` gives it more.

When OWLAPI reads RDF/XML or OWL/XML, it does not load external XML entities, and Java limits
how far XML entities can expand.
