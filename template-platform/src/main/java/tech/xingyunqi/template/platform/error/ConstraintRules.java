package tech.xingyunqi.template.platform.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Negative;
import jakarta.validation.constraints.NegativeOrZero;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.validation.metadata.ConstraintDescriptor;
import java.lang.annotation.Annotation;
import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.hibernate.validator.constraints.CodePointLength;
import org.hibernate.validator.constraints.URL;
import org.hibernate.validator.constraints.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/** Bean Validation 约束到约定 §2.3 {@code rule} 的映射。 */
public final class ConstraintRules {

    private static final Set<Class<? extends Annotation>> REQUIRED =
            Set.of(NotNull.class, NotBlank.class, NotEmpty.class);
    private static final Set<Class<? extends Annotation>> FORMAT =
            Set.of(Past.class, PastOrPresent.class, Future.class, FutureOrPresent.class);
    private static final Set<Class<? extends Annotation>> SIMPLE = Set.of(
            NotNull.class,
            NotBlank.class,
            NotEmpty.class,
            Email.class,
            URL.class,
            UUID.class,
            Min.class,
            Max.class,
            DecimalMin.class,
            DecimalMax.class,
            Positive.class,
            PositiveOrZero.class,
            Negative.class,
            NegativeOrZero.class,
            CodePointLength.class,
            Size.class,
            Pattern.class,
            Past.class,
            PastOrPresent.class,
            Future.class,
            FutureOrPresent.class);

    private ConstraintRules() {}

    /** 映射表内的约束，或根包下自定义的约束。 */
    public static boolean isMapped(Class<? extends Annotation> type) {
        return SIMPLE.contains(type) || PlatformWeb.inBasePackage(type);
    }

    public static FieldViolation violation(String field, ConstraintViolation<?> violation) {
        ConstraintDescriptor<?> descriptor = violation.getConstraintDescriptor();
        return violation(field, descriptor.getAnnotation(), violation.getInvalidValue());
    }

    static FieldViolation violation(String field, Annotation annotation, @Nullable Object value) {
        Class<? extends Annotation> type = annotation.annotationType();
        if (REQUIRED.contains(type)) {
            return FieldViolation.of(field, "required");
        }
        if (FORMAT.contains(type)) {
            return FieldViolation.of(field, "format");
        }
        return switch (annotation) {
            case Email ignored -> FieldViolation.of(field, "email");
            case URL ignored -> FieldViolation.of(field, "url");
            case UUID ignored -> FieldViolation.of(field, "uuid");
            case Min min -> new FieldViolation(field, "min", Map.of("min", min.value()));
            case Max max -> new FieldViolation(field, "max", Map.of("max", max.value()));
            case DecimalMin min -> new FieldViolation(field, "min", Map.of("min", min.value()));
            case DecimalMax max -> new FieldViolation(field, "max", Map.of("max", max.value()));
            case Positive ignored -> new FieldViolation(field, "min", Map.of("min", 0, "exclusive", true));
            case PositiveOrZero ignored -> new FieldViolation(field, "min", Map.of("min", 0));
            case Negative ignored -> new FieldViolation(field, "max", Map.of("max", 0, "exclusive", true));
            case NegativeOrZero ignored -> new FieldViolation(field, "max", Map.of("max", 0));
            case Pattern pattern -> new FieldViolation(field, "pattern", Map.of("pattern", pattern.regexp()));
            case CodePointLength length -> lengthViolation(field, length, value);
            case Size size -> sizeViolation(field, size, value);
            default -> FieldViolation.of(field, lowerCamel(type.getSimpleName()));
        };
    }

    private static FieldViolation lengthViolation(String field, CodePointLength length, @Nullable Object value) {
        int actual = value instanceof CharSequence text ? text.toString().codePointCount(0, text.length()) : 0;
        return actual < length.min()
                ? new FieldViolation(field, "minLength", Map.of("min", length.min()))
                : new FieldViolation(field, "maxLength", Map.of("max", length.max()));
    }

    private static FieldViolation sizeViolation(String field, Size size, @Nullable Object value) {
        int actual = switch (value) {
            case Collection<?> collection -> collection.size();
            case Map<?, ?> map -> map.size();
            case null -> 0;
            default -> value.getClass().isArray() ? Array.getLength(value) : 0;
        };
        return actual < size.min()
                ? new FieldViolation(field, "minItems", Map.of("min", size.min()))
                : new FieldViolation(field, "maxItems", Map.of("max", size.max()));
    }

    static String lowerCamel(String name) {
        return name.isEmpty() ? name : name.substring(0, 1).toLowerCase(Locale.ROOT) + name.substring(1);
    }
}
