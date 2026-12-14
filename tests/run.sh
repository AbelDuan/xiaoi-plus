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

# 合并编译协议 + 客户端 + MCP 纯逻辑 + 测试
#
# MCP（hook/bridge）里除 McpServerConfig / Bridge / HostTools 之外都是纯 JVM，
# 放在这里编译本身就是「它们没有 android 引用」的证明。
javac -nowarn -source 8 -target 8 -d "$OUT" \
    $(find "$ROOT/sdk-protocol/src/main/java" \
            "$ROOT/sdk-client/src/main/java" \
            "$ROOT/sdk-xiaoi/src/main/java" \
            "$ROOT/sdk-server/src/main/java" \
            "$ROOT/examples/sdk-demo/src" \
            "$ROOT/hook/src/main/java/plus/xiaoi/module/hook/bridge" \
            "$ROOT/tests/src" -name '*.java')

# SdkClientTest 用 com.sun.net.httpserver，需要 jdk.httpserver 模块
java --add-modules jdk.httpserver -cp "$OUT" plus.xiaoi.test.TestMain

# 可运行示例：第三方模块用 SDK 起一个 MCP 服务端（纯 JVM，真起端口）
echo "==> 示例（examples/sdk-demo）"
java --add-modules jdk.httpserver -cp "$OUT" plus.xiaoi.example.DemoServer | tail -1
