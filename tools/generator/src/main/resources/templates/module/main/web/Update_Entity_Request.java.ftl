package tech.xingyunqi.template.${plural}.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.${plural}.${Entity}Status;

/** 整体替换；{@code version} 取自读取时的响应。 */
public record Update${Entity}Request(
        @NotBlank @CodePointLength(max = 200) String title,
        @Nullable @CodePointLength(max = 2000) String description,
        @NotNull ${Entity}Status status,
        @Nullable LocalDate dueDate,
        @NotNull @Min(0) Long version) {}
