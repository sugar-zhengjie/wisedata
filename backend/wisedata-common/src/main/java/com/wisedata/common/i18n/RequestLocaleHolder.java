package com.wisedata.common.i18n;

import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 当前请求的展示语言（由 HTTP 过滤器根据 Accept-Language 设置，默认简体中文）。
 */
public final class RequestLocaleHolder {

    private static final ThreadLocal<Locale> LOCALE =
            ThreadLocal.withInitial(() -> Locale.SIMPLIFIED_CHINESE);

    private RequestLocaleHolder() {
    }

    public static void set(Locale locale) {
        LOCALE.set(locale != null ? locale : Locale.SIMPLIFIED_CHINESE);
    }

    public static Locale get() {
        return LOCALE.get();
    }

    public static void clear() {
        LOCALE.remove();
    }

    public static Locale parseAcceptLanguage(String header) {
        if (!StringUtils.hasText(header)) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        String first = header.split(",")[0].trim();
        if (first.isEmpty()) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        String lang = first.split(";")[0].trim().replace('-', '_');
        if (lang.isEmpty()) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        if (lang.toLowerCase(Locale.ROOT).startsWith("en")) {
            return Locale.ENGLISH;
        }
        if (lang.toLowerCase(Locale.ROOT).startsWith("zh")) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return Locale.forLanguageTag(lang.replace('_', '-'));
    }
}