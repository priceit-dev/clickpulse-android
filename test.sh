#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
echo "dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79  $JSON_JAR" | shasum -a 256 -c - >/dev/null
mkdir -p build
out=$(mktemp -d "$PWD/build/tests.XXXXXX")
p=src/kr/priceit/clickpulse
javac --release 11 -encoding UTF-8 -cp "$JSON_JAR" -d "$out" \
    "$p"/{Command,AgentRules,Wire,Identity,Failure,Callback,ChatGptAuth,ResponsesBrain}.java tests/*.java
for test in tests/*Test.java; do
    java -ea -cp "$JSON_JAR:$out" kr.priceit.clickpulse."$(basename "$test" .java)"
done
