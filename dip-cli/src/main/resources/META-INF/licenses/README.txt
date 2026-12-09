Licences of dip.jar

dip.jar holds the DIP command-line tool and every library it uses. This folder and a few other
files in the jar hold the licences.

  LICENSE                   DIP's own licence, the Apache License 2.0.
  THIRD-PARTY.txt           Every bundled library, with its version and licence. A few listed
                            libraries are not bundled as such: the separate OWLAPI modules,
                            whose classes are in owlapi-distribution; the OSGi bundles of
                            HttpClient and HttpCore and jakarta.json-api, whose classes are in
                            other listed jars; and commons-logging, which jcl-over-slf4j
                            replaces.
  META-INF/NOTICE           The notices of the libraries under the Apache License 2.0, merged.
  META-INF/licenses/NAME/   The licence and notice files that the library NAME ships in its
                            jar. automaton, jaxen and RDF4J ship none in their jars; their
                            folders hold the licence from their source repositories.
  META-INF/licenses/LGPL-3.0.txt and GPL-3.0.txt
                            The licence of HermiT, the GNU Lesser General Public License,
                            version 3. It adds permissions to the GNU General Public License,
                            version 3, so both texts are here.
  META-INF/licenses/LGPL-2.1.txt
                            The licence of GNU Trove (trove4j), the GNU Lesser General Public
                            License, version 2.1.
  META-INF/licenses/java-getopt/COPYING.LIB
                            The licence of java-getopt, the GNU Library General Public
                            License, version 2.

Libraries offered under a choice of licences

  OWLAPI is offered under the Apache License 2.0 or the GNU LGPL 3.0. DIP uses it under the
  Apache License 2.0.

  Jakarta JSON Processing (jakarta.json) is offered under the Eclipse Public License 2.0 or the
  GNU GPL 2.0 with the Classpath Exception. DIP uses it under the Eclipse Public License 2.0.
  Its source code is available from Maven Central (org.glassfish:jakarta.json:2.0.1, the
  -sources jar) and from https://github.com/eclipse-ee4j/jsonp.

Libraries under the GNU LGPL

  HermiT, GNU Trove and java-getopt are bundled without changes: their classes are in dip.jar
  exactly as they are in their own jars. To use another version of one of them, put its jar on
  the class path before dip.jar, for example

    java -cp HermiT.jar:dip.jar io.github.kodymoodley.dip.cli.Main

  (use ; instead of : on Windows). Java loads each class from the first jar that has it.

  Their source code is available from Maven Central, in the -sources jar of each:
    net.sourceforge.owlapi:org.semanticweb.hermit:1.4.5.519
    net.sf.trove4j:trove4j:3.0.3
    gnu.getopt:java-getopt:1.0.13
