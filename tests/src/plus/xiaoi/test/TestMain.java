/* SPDX-License-Identifier: Apache-2.0 */
package plus.xiaoi.test;

/**
 * 桌面测试入口：javac + java 直接跑，不依赖任何测试框架。
 *
 * <p>任何套件抛异常都算失败，避免「崩溃被当成通过」。</p>
 */
public final class TestMain {

    private TestMain() {}

    public static void main(String[] args) {
        System.out.println("==> xiaoi-sdk 纯 JVM 层单元测试");
        int failed = 0;

        failed += run("ConfigPortTest", ConfigPortTest::run);
        failed += run("OverridePolicyTest", OverridePolicyTest::run);
        failed += run("XiaoiVersionTest", XiaoiVersionTest::run);
        failed += run("SdkClientTest", () -> {
            try {
                return SdkClientTest.run();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        System.out.println();
        if (failed == 0) {
            System.out.println("==> 全部通过");
        } else {
            System.out.println("==> 失败断言总数：" + failed);
            throw new AssertionError("失败断言数：" + failed);
        }
    }

    private interface Suite {
        int run() throws Exception;
    }

    private static int run(String name, Suite suite) {
        try {
            return suite.run();
        } catch (Throwable t) {
            System.out.println("  FAIL " + name + " 套件异常: " + t);
            return 1;
        }
    }
}
