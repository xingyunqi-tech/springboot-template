package tech.xingyunqi.template.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.xingyunqi.template.jobs.RecurringTask;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
class AuthJobs {

    @Bean
    RecurringTask expiredOneTimeTokensCleanup(OneTimeTokens tokens) {
        return new RecurringTask("one-time-tokens-cleanup", "23 * * * *", tokens::deleteExpired);
    }
}
