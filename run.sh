#!/usr/bin/env bash
# Usage: ./run.sh [cli|demo|test]   (no argument = web app on http://localhost:8080)
# Env:   DB_URL, DB_USER, DB_PASS (default root/root), PORT (default 8080)
set -e
cd "$(dirname "$0")"
mkdir -p out
javac -encoding UTF-8 -d out -sourcepath src src/com/billsplitter/web/WebApp.java src/com/billsplitter/Main.java test/SelfTest.java
cp resources/schema.sql out/
CP="out:lib/*"
case "$1" in
  test) java -ea -cp out SelfTest ;;
  cli)  java -Dstdout.encoding=UTF-8 -cp "$CP" com.billsplitter.Main ;;
  demo) java -Dstdout.encoding=UTF-8 -cp "$CP" com.billsplitter.Main demo ;;
  *)    java -Dstdout.encoding=UTF-8 -cp "$CP" com.billsplitter.web.WebApp ;;
esac
