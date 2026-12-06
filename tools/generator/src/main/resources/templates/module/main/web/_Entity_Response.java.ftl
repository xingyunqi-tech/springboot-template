package tech.xingyunqi.template.${plural}.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.${plural}.${Entity};
import tech.xingyunqi.template.${plural}.${Entity}Status;

public record ${Entity}Response(
        UUID id,
        UUID ownerId,
        String title,
        @Nullable String description,
        ${Entity}Status status,
        @Nullable LocalDate dueDate,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static ${Entity}Response of(${Entity} ${name}) {
        return new ${Entity}Response(
                ${name}.id(),
                ${name}.ownerId(),
                ${name}.title(),
                ${name}.description(),
                ${name}.status(),
                ${name}.dueDate(),
                ${name}.version(),
                ${name}.createdAt(),
                ${name}.updatedAt());
    }
}
