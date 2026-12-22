#!/usr/bin/env bash
# 문자 나누기 · 엑셀 만들기 시험 (안드로이드 없이)
set -e
cd "$(dirname "$0")/.."
OUT=$(mktemp -d); S=app/src/main/java/com/daesinnam/munja
javac -encoding UTF-8 -d "$OUT" $S/Msg.java $S/Parser.java $S/Xlsx.java $S/Report.java tools/test/com/daesinnam/munja/ParserTest.java
TZ=Asia/Seoul java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" com.daesinnam.munja.ParserTest "${1:-$OUT/test.xlsx}" "${2:-$OUT/bank.xlsx}"
