package tech.xingyunqi.template.verification;

import java.util.Locale;

/** 验证码用途：{@code login} 公开，{@code bind_phone} 需登录。 */
public enum SmsScene {
    LOGIN,
    BIND_PHONE;

    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
