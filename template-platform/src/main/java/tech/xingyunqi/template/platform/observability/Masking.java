package tech.xingyunqi.template.platform.observability;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 约定 §8 日志掩码：{@code a***@example.com}、{@code +86138****0000}。 */
public final class Masking {

    private static final Pattern EMAIL =
            Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");
    private static final Pattern PHONE = Pattern.compile("(?<![\\d+])(\\+\\d{1,7})\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern CN_MOBILE = Pattern.compile("(?<![\\d+])(1\\d{2})\\d{4}(\\d{4})(?!\\d)");

    private Masking() {}

    public static String mask(String text) {
        String masked = EMAIL.matcher(text).replaceAll("$1***@$2");
        masked = PHONE.matcher(masked).replaceAll("$1****$2");
        return CN_MOBILE.matcher(masked).replaceAll("$1****$2");
    }

    public static String email(String email) {
        Matcher matcher = EMAIL.matcher(email);
        return matcher.matches() ? matcher.replaceAll("$1***@$2") : "***";
    }
}
