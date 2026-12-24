#!/bin/sh
# Runs the whole benchmark: every validator with networknt 2.0.8, then networknt 3.0.9 alone, and the report.
# Keep the machine idle. Arguments of the timing: forks, warmup and measurement iterations (default 2 3 5).
set -e
cd "$(dirname "$0")/.."
ARGS="${*:-2 3 5}"
GRADLE="../java/gradlew --no-daemon -p runner -q"
mkdir -p build
$GRADLE compare -Pnn=3.0.9
cp build/verdicts.tsv build/verdicts-nn3.tsv
$GRADLE compare -Pnn=2.0.8
RESULT=build/jmh-features.json $GRADLE jmh -Pnn=2.0.8 -Pargs="$ARGS"
ENGINES='networknt.*' RESULT=build/jmh-nn3.json $GRADLE jmh -Pnn=3.0.9 -Pargs="$ARGS"
python3 tools/report.py build/jmh-features.json build/jmh-nn3.json > build/report.md
