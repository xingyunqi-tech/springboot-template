package tech.xingyunqi.template.platform.testapp;

import java.util.List;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import tech.xingyunqi.template.platform.ratelimit.RateLimitRule;
import tech.xingyunqi.template.platform.ratelimit.RateLimitRules;

@SpringBootApplication
public class PlatformTestApplication {

    @Bean
    RateLimitRules.Contributor testRateLimitRules() {
        return () -> List.of(RateLimitRule.parse(TestController.TIGHT_RULE, "1/1h,2", false));
    }
}
