package tech.xingyunqi.template.integrations.sms;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/** 阿里云 Dysms：{@code SMS_*}；{@code SMS_MOCK_MODE} 只在非生产环境允许。 */
@ConfigurationProperties("app.sms")
public record SmsProperties(
        @Nullable String accessKeyId,
        @Nullable String accessKeySecret,
        @Nullable String signName,
        @Nullable String templateCode,
        @DefaultValue("dysmsapi.aliyuncs.com") String endpoint,
        boolean mock) {

    public boolean configured() {
        return StringUtils.hasText(accessKeyId)
                && StringUtils.hasText(accessKeySecret)
                && StringUtils.hasText(signName)
                && StringUtils.hasText(templateCode);
    }
}
