package plus.xiaoi.test;

public final class TestMain {
    public static void main(String[] args) {
        int failed = ConfigPortTest.run() + OverridePolicyTest.run() + XiaoiVersionTest.run();
        if (failed != 0) throw new AssertionError("失败断言数：" + failed);
    }
}
