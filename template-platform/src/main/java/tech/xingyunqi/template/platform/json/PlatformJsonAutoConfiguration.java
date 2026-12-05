package tech.xingyunqi.template.platform.json;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** 约定 §2.3、§4 的 Jackson 设置。 */
@AutoConfiguration(before = JacksonAutoConfiguration.class)
public final class PlatformJsonAutoConfiguration {

    @Bean
    PlatformJsonCustomizer platformJsonCustomizer() {
        return new PlatformJsonCustomizer();
    }
}
