package tech.xingyunqi.template.platform.error;

import java.util.List;
import java.util.Map;

/** 422 {@code common.validationFailed}。 */
public class ValidationException extends AppException {

    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> violations;

    public ValidationException(List<FieldViolation> violations) {
        super(ErrorCode.VALIDATION_FAILED);
        this.violations = List.copyOf(violations);
    }

    public static ValidationException of(String field, String rule) {
        return new ValidationException(List.of(FieldViolation.of(field, rule)));
    }

    public static ValidationException of(String field, String rule, Map<String, Object> params) {
        return new ValidationException(List.of(new FieldViolation(field, rule, params)));
    }

    public List<FieldViolation> violations() {
        return violations;
    }
}
