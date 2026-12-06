package tech.xingyunqi.template.sessions;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.xingyunqi.template.jobs.RecurringTask;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
class SessionJobs {

    @Bean
    RecurringTask expiredSessionsCleanup(SessionService sessions) {
        return new RecurringTask("sessions-cleanup", "17 * * * *", sessions::deleteExpired);
    }
}
