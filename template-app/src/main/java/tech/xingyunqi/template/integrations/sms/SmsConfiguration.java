package tech.xingyunqi.template.integrations.sms;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SmsProperties.class)
class SmsConfiguration {

    @Bean
    SmsSender smsSender(SmsProperties properties, PlatformProperties platform, JsonMapper mapper, Clock clock) {
        if (!properties.mock()) {
            return new AliyunSmsSender(properties, mapper, clock);
        }
        if (platform.production()) {
            throw new IllegalStateException("SMS_MOCK_MODE is not allowed with APP_ENV=production");
        }
        return new MockSmsSender();
    }
}
