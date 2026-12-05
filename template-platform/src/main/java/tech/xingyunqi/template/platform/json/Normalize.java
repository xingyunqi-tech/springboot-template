package tech.xingyunqi.template.platform.json;

import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** 约定 §4 邮箱与手机号规范化。 */
public final class Normalize {

    public static final String E164 = "^\\+[1-9]\\d{6,14}$";

    private static final Pattern CN_MOBILE = Pattern.compile("^1\\d{10}$");

    private Normalize() {}

    public static @Nullable String email(@Nullable String value) {
        return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
    }

    /** 11 位中国大陆号码补 {@code +86}；其他输入去首尾空白后原样返回，由 {@link #E164} 校验。 */
    public static @Nullable String phone(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return CN_MOBILE.matcher(text).matches() ? "+86" + text : text;
    }
}
