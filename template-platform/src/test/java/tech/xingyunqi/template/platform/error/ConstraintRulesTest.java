package tech.xingyunqi.template.platform.error;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Negative;
import jakarta.validation.constraints.NegativeOrZero;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;
import org.hibernate.validator.constraints.CodePointLength;
import org.hibernate.validator.constraints.URL;
import org.hibernate.validator.constraints.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ConstraintRulesTest {

    @SuppressWarnings("unused")
    static final class Fields {
        @NotEmpty
        String required;

        @Future
        String future;

        @Email
        String email;

        @URL
        String url;

        @UUID
        String uuid;

        @Min(2)
        int min;

        @Max(9)
        int max;

        @DecimalMin("1.5")
        String decimalMin;

        @DecimalMax("8.5")
        String decimalMax;

        @Positive
        int positive;

        @PositiveOrZero
        int positiveOrZero;

        @Negative
        int negative;

        @NegativeOrZero
        int negativeOrZero;

        @Pattern(regexp = "^a+$")
        String pattern;

        @CodePointLength(min = 2, max = 4)
        String length;

        @Size(min = 1, max = 3)
        List<String> size;

        @AssertTrue
        boolean accepted;
    }

    private static FieldViolation of(String field, @Nullable Object value) throws NoSuchFieldException {
        Annotation annotation = Fields.class.getDeclaredField(field).getAnnotations()[0];
        return ConstraintRules.violation(field, annotation, value);
    }

    private static void expect(String field, @Nullable Object value, String rule, Map<String, Object> params)
            throws NoSuchFieldException {
        FieldViolation violation = of(field, value);
        assertThat(violation.rule()).isEqualTo(rule);
        assertThat(violation.params()).isEqualTo(params);
    }

    @Test
    void mapsConstraintsToConventionRules() throws Exception {
        expect("required", null, "required", Map.of());
        expect("future", null, "format", Map.of());
        expect("email", "x", "email", Map.of());
        expect("url", "x", "url", Map.of());
        expect("uuid", "x", "uuid", Map.of());
        expect("min", 1, "min", Map.of("min", 2L));
        expect("max", 10, "max", Map.of("max", 9L));
        expect("decimalMin", "1", "min", Map.of("min", "1.5"));
        expect("decimalMax", "9", "max", Map.of("max", "8.5"));
        expect("positive", 0, "min", Map.of("min", 0, "exclusive", true));
        expect("positiveOrZero", -1, "min", Map.of("min", 0));
        expect("negative", 0, "max", Map.of("max", 0, "exclusive", true));
        expect("negativeOrZero", 1, "max", Map.of("max", 0));
        expect("pattern", "b", "pattern", Map.of("pattern", "^a+$"));
        expect("accepted", false, "assertTrue", Map.of());
    }

    @Test
    void distinguishesTooShortFromTooLong() throws Exception {
        expect("length", "😀", "minLength", Map.of("min", 2));
        expect("length", "😀😀😀😀😀", "maxLength", Map.of("max", 4));
        expect("length", null, "minLength", Map.of("min", 2));
        expect("size", List.of(), "minItems", Map.of("min", 1));
        expect("size", List.of("a", "b", "c", "d"), "maxItems", Map.of("max", 3));
        expect("size", Map.of(), "minItems", Map.of("min", 1));
        expect("size", new int[5], "maxItems", Map.of("max", 3));
        expect("size", null, "minItems", Map.of("min", 1));
        expect("size", "text", "minItems", Map.of("min", 1));
    }

    @Test
    void reportsWhetherConstraintIsMapped() {
        assertThat(ConstraintRules.isMapped(Email.class)).isTrue();
        assertThat(ConstraintRules.isMapped(AssertTrue.class)).isFalse();
        assertThat(ConstraintRules.lowerCamel("")).isEmpty();
    }
}
