package tech.xingyunqi.template.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.LocaleResolver;

/** 约定 §6 {@code Accept-Language}：按 q 值匹配 zh / en，区域标签只看主语言。 */
public final class AcceptLanguageLocaleResolver implements LocaleResolver {

    public static final List<String> SUPPORTED = List.of("zh", "en");

    private final Locale defaultLocale;

    public AcceptLanguageLocaleResolver(String defaultLanguage) {
        if (!SUPPORTED.contains(defaultLanguage)) {
            throw new IllegalArgumentException(
                    "APP_DEFAULT_LOCALE must be one of " + SUPPORTED + "; got \"" + defaultLanguage + "\"");
        }
        this.defaultLocale = Locale.forLanguageTag(defaultLanguage);
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        return resolve(request.getHeader("Accept-Language"));
    }

    public Locale resolve(@Nullable String header) {
        if (header == null || header.isBlank()) {
            return defaultLocale;
        }
        List<Locale.LanguageRange> ranges;
        try {
            ranges = Locale.LanguageRange.parse(header);
        } catch (IllegalArgumentException e) {
            return defaultLocale;
        }
        for (Locale.LanguageRange range : ranges) {
            if (range.getWeight() <= 0) {
                continue;
            }
            String tag = range.getRange();
            if (tag.equals("*")) {
                return defaultLocale;
            }
            int dash = tag.indexOf('-');
            String language = dash < 0 ? tag : tag.substring(0, dash);
            if (SUPPORTED.contains(language)) {
                return Locale.forLanguageTag(language);
            }
        }
        return defaultLocale;
    }

    @Override
    public void setLocale(HttpServletRequest request, @Nullable HttpServletResponse response, @Nullable Locale locale) {
        throw new UnsupportedOperationException("Locale is resolved from Accept-Language");
    }
}
