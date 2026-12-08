#!/usr/bin/env bash
# Checks the expectations in test-cases/ against the reference reasoner.
# Needs JDK 25 (JAVA_HOME); the Maven wrapper downloads Maven. Optional arguments: case ids to run.
set -euo pipefail

cd "$(dirname "$0")"
../mvnw -B -q compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
sep=":"; [[ "${OS:-}" == "Windows_NT" ]] && sep=";"
java -cp "target/classes${sep}$(cat target/cp.txt)" io.github.kodymoodley.dip.reference.CaseRunner ../test-cases "$@"
