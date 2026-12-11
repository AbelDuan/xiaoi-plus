//! 系统提示词合并（纯函数，无 I/O）。
//!
//! 小爱的系统提示词可能从多个出口取到（配置对象 getter、AgentDefinition 字段、
//! facade 解析结果），同一条串会被依次处理。所以合并必须**幂等**：注入内容包在
//! 一对标记里，已有标记时整段原位替换，多轮请求不会越加越长。
//!
//! 两条模式：
//!
//! - `append`（默认）：保留原提示词，注入块放在末尾；
//! - `replace`：用注入块覆盖原提示词（风险高，只在用户显式选择时使用）。
//!
//! 失败即原样：内容为空时返回原串，绝不返回空串把原生提示词抹掉。

/// 注入块起始标记。
pub const MARKER: &str = "<!-- xiaoi-sdk:prompt v1 -->";
/// 注入块结束标记。
pub const MARKER_END: &str = "<!-- /xiaoi-sdk:prompt v1 -->";
/// 粗检测前缀（兼容未来的 v2 标记）。
pub const MARKER_PREFIX: &str = "<!-- xiaoi-sdk:prompt";

/// 追加模式。
pub const MODE_APPEND: &str = "append";
/// 替换模式。
pub const MODE_REPLACE: &str = "replace";

/// 是否替换模式（大小写、空白容忍）。
pub fn is_replace(mode: &str) -> bool {
    mode.trim().eq_ignore_ascii_case(MODE_REPLACE)
}

/// 把用户提示词包进去重标记。空内容返回空串。
pub fn block(addition: &str) -> String {
    let text = addition.trim();
    if text.is_empty() {
        return String::new();
    }
    format!("{MARKER}\n{text}\n{MARKER_END}")
}

/// 把注入内容合并进现有提示词。
///
/// - `addition` 为空：返回 `current` 原样；
/// - `replace` 模式：返回注入块（覆盖原值）；
/// - 已有标记：原位替换那段，避免重复累积；
/// - 其余：追加到末尾，空行分隔。
pub fn merge(current: &str, addition: &str, mode: &str) -> String {
    let block = block(addition);
    if block.is_empty() {
        return current.to_string();
    }
    if is_replace(mode) {
        return block;
    }
    if current.trim().is_empty() {
        return block;
    }
    if let Some(begin) = current.find(MARKER_PREFIX) {
        if let Some(rel_end) = current[begin..].find(MARKER_END) {
            let end = begin + rel_end + MARKER_END.len();
            return format!("{}{}{}", &current[..begin], block, &current[end..]);
        }
        // 有头无尾（例如上一次注入被截断）：从标记处整体替换到结尾。
        return format!("{}{}", &current[..begin], block);
    }
    format!("{current}\n\n{block}")
}

// ------------------------------------------------------------------ 占位符

/// 日期占位符。
pub const PH_DATE: &str = "{{date}}";
/// 时间占位符。
pub const PH_TIME: &str = "{{time}}";
/// 模型占位符。
pub const PH_MODEL: &str = "{{model}}";
/// 设备占位符。
pub const PH_DEVICE: &str = "{{device}}";

/// 渲染变量快照。空串表示「该变量无值」。
#[derive(Debug, Default, Clone, Copy)]
pub struct Vars<'a> {
    pub date: &'a str,
    pub time: &'a str,
    pub model: &'a str,
    pub device: &'a str,
}

/// 渲染模板里的占位符。
///
/// <p>三条规则：</p>
/// <ul>
///   <li><b>一次性扫描</b>：替换后的值不会被再次展开（模型名里恰好含
///       {@code {{date}}} 也不会被替换第二次）</li>
///   <li><b>未知占位符原样保留</b>：写错变量名应当看得见，而不是被静默吞掉</li>
///   <li><b>空模板返回空串</b>：调用方据此判断「没配置」</li>
/// </ul>
pub fn render(template: &str, vars: &Vars) -> String {
    if template.is_empty() {
        return String::new();
    }
    let table = [
        (PH_DATE, vars.date),
        (PH_TIME, vars.time),
        (PH_MODEL, vars.model),
        (PH_DEVICE, vars.device),
    ];
    let mut out = String::with_capacity(template.len() + 32);
    let bytes = template.as_bytes();
    let mut i = 0;
    while i < template.len() {
        if bytes[i] == b'{' {
            if let Some(&(key, value)) = table.iter().find(|(k, _)| template[i..].starts_with(*k)) {
                out.push_str(value);
                i += key.len();
                continue;
            }
        }
        // 按字符前进，保证 UTF-8 边界（中文提示词是常态）。
        let ch = template[i..].chars().next().expect("i 始终在字符边界");
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_addition_keeps_current() {
        assert_eq!(merge("原生", "", MODE_APPEND), "原生");
        assert_eq!(merge("原生", "   \n", MODE_APPEND), "原生");
        assert_eq!(block("  "), "");
    }

    #[test]
    fn append_adds_block_after_original() {
        let out = merge("原生提示词", "回答要简洁", MODE_APPEND);
        assert!(out.starts_with("原生提示词\n\n"));
        assert!(out.contains("回答要简洁"));
        assert!(out.contains(MARKER) && out.ends_with(MARKER_END));
    }

    #[test]
    fn append_into_empty_returns_block_only() {
        let out = merge("", "回答要简洁", MODE_APPEND);
        assert_eq!(out, block("回答要简洁"));
    }

    #[test]
    fn merge_is_idempotent() {
        let once = merge("原生", "回答要简洁", MODE_APPEND);
        let twice = merge(&once, "回答要简洁", MODE_APPEND);
        assert_eq!(once, twice);
        assert_eq!(twice.matches(MARKER).count(), 1);
    }

    #[test]
    fn merge_replaces_old_injection() {
        let once = merge("原生", "旧提示词", MODE_APPEND);
        let out = merge(&once, "新提示词", MODE_APPEND);
        assert!(!out.contains("旧提示词"));
        assert!(out.contains("新提示词"));
        assert!(out.contains("原生"), "原有内容必须保留");
    }

    #[test]
    fn replace_mode_overrides_original() {
        let out = merge("原生提示词", "只有这句", MODE_REPLACE);
        assert_eq!(out, block("只有这句"));
        assert!(!out.contains("原生提示词"));
        assert!(is_replace("  REPLACE "));
        assert!(!is_replace("append"));
    }

    #[test]
    fn unknown_mode_falls_back_to_append() {
        let out = merge("原生", "补充", "oops");
        assert!(out.starts_with("原生"));
        assert!(out.contains("补充"));
    }

    #[test]
    fn truncated_previous_injection_is_repaired() {
        let broken = format!("原生\n{MARKER}\n写了一半");
        let out = merge(&broken, "完整内容", MODE_APPEND);
        assert!(!out.contains("写了一半"));
        assert!(out.contains("完整内容"));
        assert!(out.ends_with(MARKER_END));
    }

    // ------------------------------------------------------------ render

    fn vars() -> Vars<'static> {
        Vars {
            date: "2026-12-11",
            time: "15:47",
            model: "deepseek-chat",
            device: "Vector v2.2",
        }
    }

    #[test]
    fn render_substitutes_all_placeholders() {
        let out = render(
            "今天是 {{date}} {{time}}，模型 {{model}}，设备 {{device}}。",
            &vars(),
        );
        assert_eq!(out, "今天是 2026-12-11 15:47，模型 deepseek-chat，设备 Vector v2.2。");
    }

    #[test]
    fn render_keeps_unknown_placeholders() {
        let out = render("已知 {{date}}，未知 {{weather}} 与 {{ model }}", &vars());
        assert_eq!(out, "已知 2026-12-11，未知 {{weather}} 与 {{ model }}");
    }

    #[test]
    fn render_is_single_pass() {
        // 模型名里含占位符文本，不能被二次展开
        let v = Vars {
            date: "D",
            time: "T",
            model: "{{date}}",
            device: "X",
        };
        assert_eq!(render("[{{model}}]", &v), "[{{date}}]");
    }

    #[test]
    fn render_empty_template_and_no_placeholder() {
        assert_eq!(render("", &vars()), "");
        assert_eq!(render("没有占位符", &vars()), "没有占位符");
    }

    #[test]
    fn render_empty_vars_produces_empty_values() {
        let empty = Vars::default();
        assert_eq!(render("d={{date}} m={{model}}", &empty), "d= m=");
    }

    #[test]
    fn render_handles_multibyte_boundaries() {
        // 中文字符按字符前进，不能按字节切片
        let out = render("中文{{device}}中文", &vars());
        assert_eq!(out, "中文Vector v2.2中文");
    }
}
