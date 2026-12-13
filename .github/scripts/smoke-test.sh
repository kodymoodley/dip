#!/usr/bin/env bash
# Runs dip.jar as a user would and checks a few answers: one ontology in functional syntax from
# test-cases/, and one in RDF/XML written below. It catches a jar that does not start or that is
# missing a parser, which the tests cannot see because they do not run the packaged jar.
# The build workflow runs it on every push and the release workflow runs it before publishing.
#
# Usage, from the repository folder: .github/scripts/smoke-test.sh dip-cli/target/dip.jar
set -euo pipefail

jar=$1
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

dip() {
  java -jar "$jar" "$@"
}

# Fails unless the output holds the expected line exactly.
expect_line() {
  local what=$1 line=$2 output=$3
  if ! grep -qxF -- "$line" <<<"$output"; then
    echo "::error::$what: the output has no line '$line'. The output was:"
    echo "$output"
    exit 1
  fi
}

version=$(dip --version)
if [[ $version != dip* ]]; then
  echo "::error::dip --version does not start with 'dip':"
  echo "$version"
  exit 1
fi

dip rank test-cases/drowning-penguins.ofn >/dev/null
answer=$(dip entails test-cases/drowning-penguins.ofn "Penguin SubClassOf HasWings")
expect_line "functional syntax" "  rational          no" "$answer"
expect_line "functional syntax" "  lexicographic     yes" "$answer"

# Robins are birds and birds usually fly. Penguins are birds that never fly.
cat >"$work/birds.rdf" <<'XML'
<?xml version="1.0"?>
<rdf:RDF xmlns:owl="http://www.w3.org/2002/07/owl#"
         xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
         xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
         xmlns:dip="http://cair.org.za/">
  <owl:Ontology rdf:about="http://example.org/dip/smoke"/>
  <owl:AnnotationProperty rdf:about="http://cair.org.za/defeasible"/>
  <owl:Class rdf:about="http://example.org/dip/smoke#Flies"/>
  <owl:Class rdf:about="http://example.org/dip/smoke#Bird">
    <rdfs:subClassOf rdf:resource="http://example.org/dip/smoke#Flies"/>
  </owl:Class>
  <owl:Axiom>
    <owl:annotatedSource rdf:resource="http://example.org/dip/smoke#Bird"/>
    <owl:annotatedProperty rdf:resource="http://www.w3.org/2000/01/rdf-schema#subClassOf"/>
    <owl:annotatedTarget rdf:resource="http://example.org/dip/smoke#Flies"/>
    <dip:defeasible rdf:datatype="http://www.w3.org/2001/XMLSchema#boolean">true</dip:defeasible>
  </owl:Axiom>
  <owl:Class rdf:about="http://example.org/dip/smoke#Robin">
    <rdfs:subClassOf rdf:resource="http://example.org/dip/smoke#Bird"/>
  </owl:Class>
  <owl:Class rdf:about="http://example.org/dip/smoke#Penguin">
    <rdfs:subClassOf rdf:resource="http://example.org/dip/smoke#Bird"/>
    <owl:disjointWith rdf:resource="http://example.org/dip/smoke#Flies"/>
  </owl:Class>
</rdf:RDF>
XML

answer=$(dip entails "$work/birds.rdf" "Robin SubClassOf Flies")
expect_line "RDF/XML" "  strict            no" "$answer"
expect_line "RDF/XML" "  rational          yes" "$answer"
answer=$(dip entails "$work/birds.rdf" "Penguin SubClassOf Flies")
expect_line "RDF/XML" "  rational          no" "$answer"

echo "dip.jar answered as expected."
