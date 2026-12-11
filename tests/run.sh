#!/usr/bin/env bash
# 桌面单元测试：javac + java，零依赖（无 JUnit / 无 Gradle / 无 android.jar）。
#
# 只编译纯 JVM 层（sdk-protocol / sdk-client / core）+ 测试源码；
# 编译通过本身就证明这几层没有 android 引用。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/tests/.build"

rm -rf "$OUT"; mkdir -p "$OUT"

# 先单编 sdk-protocol（空 classpath）：证明它不依赖任何上层。
mkdir -p "$OUT/protocol-only"
javac -nowarn -source 8 -target 8 -d "$OUT/protocol-only" \
    $(find "$ROOT/sdk-protocol/src/main/java" -name '*.java')

# 合并编译纯 JVM 层 + 测试源码
javac -nowarn -source 17 -target 17 -d "$OUT" \
    $(find "$ROOT/sdk-protocol/src/main/java" "$ROOT/sdk-client/src/main/java" \
            "$ROOT/core/src/main/java" "$ROOT/tests/src" -name '*.java')

java -cp "$OUT" plus.xiaoi.test.TestMain
