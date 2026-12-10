#!/usr/bin/env bash
# Compila a lógica do jogo + a biblioteca nativa na máquina atual e roda o teste headless.
# Uso: tools/run_tests.sh [minutos_simulados]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${TMPDIR:-/tmp}/racas_build"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/lib"

JAVA_HOME_DIR="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(which javac)")")")}"
CPP="$ROOT/app/src/main/cpp"

gcc -O2 -fPIC -c "$CPP/rng.c" -o "$OUT/rng.o"
g++ -O2 -std=c++17 -fPIC -shared -I"$JAVA_HOME_DIR/include" -I"$JAVA_HOME_DIR/include/linux" \
    -I"$CPP" "$CPP/racas.cpp" "$OUT/rng.o" -o "$OUT/lib/libracas.so"

javac -encoding UTF-8 -d "$OUT/classes" "$ROOT"/app/src/main/java/com/racas/evolucao/game/*.java "$ROOT/tools/HeadlessTest.java"
java -Djava.library.path="$OUT/lib" -cp "$OUT/classes" HeadlessTest "${1:-30}" 2>&1 | grep -v "Picked up"
