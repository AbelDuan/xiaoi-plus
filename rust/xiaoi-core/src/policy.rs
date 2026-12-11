//! 改写决策（纯函数，无 I/O）。
//!
//! 把「什么时候改写、什么时候不动」从 hook 代码里抽出来，单独可测。
//! 每条规则都对应一个真实的失败模式：
//!
//! - **暂停不等于清空**：`enabled=false` 时返回 `None`（不改写），
//!   让请求回到小爱官方模型；而不是返回空串把小爱搞坏。
//! - **空值不覆盖**：只填了 model 没填 baseUrl 时，不能把 baseUrl 改成空串，
//!   否则请求会打到不存在的地址。
//! - **单项独立**：baseUrl / apiKey / model 三个 getter 各自判断，
//!   允许「只换模型、继续用官方端点」这种部分配置。

/// 决定某个 getter 是否应该被改写。
///
/// - `enabled`：显式启用位（暂停时一律不改写）
/// - `configured`：配置里的目标值
///
/// 返回 `Some(值)` 表示需要替换；`None` 表示不改写，保持小爱原值。
pub fn override_value(enabled: bool, configured: Option<&str>) -> Option<&str> {
    if !enabled {
        return None;
    }
    match configured {
        Some(v) if !v.is_empty() => Some(v),
        _ => None,
    }
}

/// 是否应该声明第三方 provider 标识。
///
/// 只有启用且开启 marker 时才算，避免暂停态还在请求头里留痕。
pub fn provider_id<'a>(enabled: bool, marker: bool, id: Option<&'a str>) -> Option<&'a str> {
    if !enabled || !marker {
        return None;
    }
    match id {
        Some(v) if !v.is_empty() => Some(v),
        _ => None,
    }
}

/// 第三方模型是否支持看图。暂停态返回 false 表示「不覆盖」，让小爱用它的结论。
pub fn supports_vision(enabled: bool) -> bool {
    enabled
}

/// 整体是否生效：显式开启，且 baseUrl + model 齐全。
///
/// 三个字段都不全时即使 enabled=true 也不应工作——否则会把小爱指向不可用的端点。
pub fn is_active(enabled: bool, base_url: Option<&str>, model: Option<&str>) -> bool {
    if !enabled {
        return false;
    }
    !matches!(base_url, None | Some("")) && !matches!(model, None | Some(""))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn disabled_never_overrides() {
        assert_eq!(override_value(false, Some("https://x")), None);
        assert_eq!(override_value(false, None), None);
    }

    #[test]
    fn empty_value_is_not_applied() {
        assert_eq!(override_value(true, Some("")), None);
        assert_eq!(override_value(true, None), None);
    }

    #[test]
    fn enabled_with_value_overrides() {
        assert_eq!(override_value(true, Some("https://x")), Some("https://x"));
        assert_eq!(override_value(true, Some("m1")), Some("m1"));
    }

    #[test]
    fn provider_id_requires_enabled_and_marker() {
        assert_eq!(provider_id(true, true, Some("xiaoi-plus")), Some("xiaoi-plus"));
        assert_eq!(provider_id(false, true, Some("xiaoi-plus")), None);
        assert_eq!(provider_id(true, false, Some("xiaoi-plus")), None);
        assert_eq!(provider_id(true, true, Some("")), None);
        assert_eq!(provider_id(true, true, None), None);
    }

    #[test]
    fn vision_follows_enabled() {
        assert!(supports_vision(true));
        assert!(!supports_vision(false));
    }

    #[test]
    fn active_requires_enabled_and_both_fields() {
        assert!(is_active(true, Some("https://x"), Some("m")));
        assert!(!is_active(false, Some("https://x"), Some("m")));
        assert!(!is_active(true, Some(""), Some("m")));
        assert!(!is_active(true, Some("https://x"), Some("")));
        assert!(!is_active(true, None, Some("m")));
        assert!(!is_active(true, Some("https://x"), None));
    }
}
