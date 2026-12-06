package tech.xingyunqi.template.users;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.xingyunqi.template.jobs.RecurringTask;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
class UserJobs {

    @Bean
    RecurringTask pendingUserPurges(UserPurgeDispatcher dispatcher) {
        return new RecurringTask("users-purge-pending", "*/15 * * * *", dispatcher::enqueuePending);
    }

    @Bean
    @ConditionalOnMissingBean
    UserDeletedPublisher userDeletedPublisher(JsonMapper json, PlatformProperties platform, Clock clock) {
        return new LoggingUserDeletedPublisher(json, platform, clock);
    }
}
