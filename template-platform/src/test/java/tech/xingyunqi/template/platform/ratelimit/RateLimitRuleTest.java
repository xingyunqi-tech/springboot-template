package tech.xingyunqi.template.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class RateLimitRuleTest {

    @Test
    void parsesRatePeriodAndBurst() {
        RateLimitRule rule = RateLimitRule.parse("svc-default", "600/1m,100", false);
        assertThat(rule.rate()).isEqualTo(600);
        assertThat(rule.period()).isEqualTo(Duration.ofMinutes(1));
        assertThat(rule.burst()).isEqualTo(100);
        assertThat(rule.intervalMillis()).isEqualTo(100);
        assertThat(rule.key("u:1")).isEqualTo("rl:svc-default:u:1");
        assertThat(RateLimitRule.parse("a", "10/30s,2", false).period()).isEqualTo(Duration.ofSeconds(30));
        assertThat(RateLimitRule.parse("a", "10 / 1h , 2", false).period()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void rejectsMalformedSpecifications() {
        assertThatThrownBy(() -> RateLimitRule.parse("a", "600/m", false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RateLimitRule.parse("a", "0/1m,1", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RateLimitRule.parse("a", "1/1m,0", false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registersSharedDefaultAndPrivateRules() {
        RateLimitRule own = RateLimitRule.parse("svc-orders", "5/1m,1", false);
        RateLimitRules rules = new RateLimitRules("svc", "600/1m,100", List.of(() -> List.of(own)));
        assertThat(rules.defaultRule().name()).isEqualTo("svc-default");
        assertThat(rules.get("svc-orders")).isEqualTo(own);
        assertThat(rules.get(SharedRules.AUTH_LOGIN.name())).isEqualTo(SharedRules.AUTH_LOGIN);
        assertThatThrownBy(() -> rules.get("missing")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsPrivateRulesWithoutServicePrefixOrDuplicated() {
        RateLimitRule foreign = RateLimitRule.parse("other-orders", "5/1m,1", false);
        assertThatThrownBy(() -> new RateLimitRules("svc", "600/1m,100", List.of(() -> List.of(foreign))))
                .isInstanceOf(IllegalStateException.class);
        RateLimitRule own = RateLimitRule.parse("svc-orders", "5/1m,1", false);
        assertThatThrownBy(() -> new RateLimitRules("svc", "600/1m,100", List.of(() -> List.of(own, own))))
                .isInstanceOf(IllegalStateException.class);
    }
}
