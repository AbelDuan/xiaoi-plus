#!/usr/bin/env bash
# 桌面单元测试：javac + java，零依赖（无 JUnit / 无 Gradle / 无 android.jar）。
#
# 只编译纯 JVM 层（sdk-protocol / sdk-client）+ 测试源码；
# 编译通过本身就证明这两层没有 android 引用、也没有第三方依赖。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/tests/.build"

rm -rf "$OUT"; mkdir -p "$OUT"

# 先用空 classpath 单编协议层：证明它不依赖任何上层。
mkdir -p "$OUT/protocol-only"
javac -nowarn -source 8 -target 8 -d "$OUT/protocol-only" \
    $(find "$ROOT/sdk-protocol/src/main/java" -name '*.java')

# 合并编译协议 + 客户端 + 测试
javac -nowarn -source 8 -target 8 -d "$OUT" \
    $(find "$ROOT/sdk-protocol/src/main/java" \
            "$ROOT/sdk-client/src/main/java" \
            "$ROOT/tests/src" -name '*.java')

# SdkClientTest 用 com.sun.net.httpserver，需要 jdk.httpserver 模块
java --add-modules jdk.httpserver -cp "$OUT" plus.xiaoi.test.TestMain
