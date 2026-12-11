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
}
