/* SPDX-License-Identifier: GPL-3.0 */
package plus.xiaoi.module.hook;

import java.util.List;
import java.util.Map;

import plus.xiaoi.module.Json;
import plus.xiaoi.module.core.Contract;
import plus.xiaoi.module.hook.bridge.ConfigWrite;
import plus.xiaoi.sdk.HttpTransport;

/**
 * 写 relay 的客户端（hook 侧，跑在小爱进程里）。
 *
 * <p>把「写配置」转给 App 进程的 8772——hook 侧的 {@code RemotePreferences}
 * 是只读代理，自己写不了。</p>
 *
 * <p>复用 SDK 的 {@link HttpTransport}：它已经处理了超时、Authorization 头、
 * 连接失败与状态码语义，没必要在这个 30 行的胶水里再手搓一遍 socket。</p>
 *
 * <p>失败一定要说清是哪一种：App 没起来、令牌不对、被白名单拒绝，三种的处置
 * 完全不同。含糊成「写入失败」只会让人去查错地方。</p>
 */
final class PrefsRelay {

    private PrefsRelay() {}

    /**
     * 应用一组写操作。
     *
     * @return 成功返回 {@code null}；失败返回可直接展示给调用的错误信息
     */
    static String apply(String token, List<ConfigWrite.Op> ops) {
        if (token == null || token.length() == 0) {
            return "未配置访问令牌，无法写入（请先在设置页生成）";
        }
        if (ops == null || ops.isEmpty()) {
            return "没有要写入的项";
        }

        Map<String, Object> body = Json.obj();
        List<Object> arr = Json.arr();
        for (ConfigWrite.Op op : ops) {
            Map<String, Object> row = Json.obj();
            row.put("key", op.key);
            row.put("value", op.isBool() ? (Object) Boolean.valueOf(op.boolValue)
                    : (Object) op.stringValue);
            arr.add(row);
        }
        body.put("ops", arr);

        HttpTransport http = new HttpTransport(
                "http://127.0.0.1:" + Contract.RELAY_PORT, token, 1500, 3000);
        HttpTransport.Response r = http.postJson("/config", Json.write(body));

        if (r.unreachable()) {
            return "APP_NOT_RUNNING：设置页进程未运行，请先打开一次小爱 SDK 设置页";
        }
        if (r.code == 401) {
            return "App 侧令牌不匹配（可能刚改过令牌），请在设置页重新保存";
        }
        if (r.ok()) {
            return null;
        }
        String detail = errorOf(r.body);
        return detail.length() > 0 ? detail : ("写入失败（HTTP " + r.code + "）");
    }

    /** relay 的错误体是 {@code {"ok":false,"code":..,"error":".."}}。 */
    private static String errorOf(String body) {
        if (body == null || body.length() == 0) return "";
        try {
            Object parsed = Json.read(body);
            if (parsed instanceof Map) {
                String err = Json.optString((Map<?, ?>) parsed, "error", "");
                if (err.length() > 0) return err;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
