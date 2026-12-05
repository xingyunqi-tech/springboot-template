package tech.xingyunqi.template.platform.error;

import java.util.Map;

/** 约定 §2.3 的一项校验失败；{@code message} 在写出时按 {@code validation.<rule>} 翻译。 */
public record FieldViolation(String field, String rule, Map<String, Object> params) {

    public FieldViolation {
        params = Map.copyOf(params);
    }

    public static FieldViolation of(String field, String rule) {
        return new FieldViolation(field, rule, Map.of());
    }
}
