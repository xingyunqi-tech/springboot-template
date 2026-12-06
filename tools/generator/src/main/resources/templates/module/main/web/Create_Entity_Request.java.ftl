package tech.xingyunqi.template.${plural}.web;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;

public record Create${Entity}Request(
        @NotBlank @CodePointLength(max = 200) String title,
        @Nullable @CodePointLength(max = 2000) String description,
        @Nullable LocalDate dueDate) {}
