package tech.xingyunqi.template.platform.config;

import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

final class OnTextCondition extends SpringBootCondition {

    @Override
    public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Map<String, @Nullable Object> attributes =
                Objects.requireNonNull(metadata.getAnnotationAttributes(ConditionalOnText.class.getName()));
        String name = (String) Objects.requireNonNull(attributes.get("value"));
        return StringUtils.hasText(context.getEnvironment().getProperty(name))
                ? ConditionOutcome.match(name + " has text")
                : ConditionOutcome.noMatch(name + " is not set");
    }
}
