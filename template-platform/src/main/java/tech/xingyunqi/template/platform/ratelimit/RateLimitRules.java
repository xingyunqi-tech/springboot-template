package tech.xingyunqi.template.platform.ratelimit;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 本服务可用的规则：约定 §11.6 共享规则、内置 {@code {service}-default} 与各模块声明的私有规则。 */
public final class RateLimitRules {

    /** 由各模块提供 bean 声明私有规则；规则名必须以 {@code {OTEL_SERVICE_NAME}-} 开头。 */
    @FunctionalInterface
    public interface Contributor {
        List<RateLimitRule> rules();
    }

    private final Map<String, RateLimitRule> rules;
    private final RateLimitRule defaultRule;

    public RateLimitRules(String serviceName, String defaultSpec, Collection<Contributor> contributors) {
        Map<String, RateLimitRule> all = new LinkedHashMap<>();
        SharedRules.ALL.forEach(rule -> all.put(rule.name(), rule));
        this.defaultRule = RateLimitRule.parse(serviceName + "-default", defaultSpec, false);
        all.put(defaultRule.name(), defaultRule);
        for (Contributor contributor : contributors) {
            for (RateLimitRule rule : contributor.rules()) {
                if (rule.shared() || !rule.name().startsWith(serviceName + "-")) {
                    throw new IllegalStateException(
                            "Private rate limit rule names must start with " + serviceName + "-: " + rule.name());
                }
                if (all.putIfAbsent(rule.name(), rule) != null) {
                    throw new IllegalStateException("Duplicate rate limit rule " + rule.name());
                }
            }
        }
        this.rules = Map.copyOf(all);
    }

    public RateLimitRule get(String name) {
        RateLimitRule rule = rules.get(name);
        if (rule == null) {
            throw new IllegalStateException("Unknown rate limit rule " + name);
        }
        return rule;
    }

    public RateLimitRule defaultRule() {
        return defaultRule;
    }
}
