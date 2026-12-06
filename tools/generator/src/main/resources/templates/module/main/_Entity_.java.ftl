package tech.xingyunqi.template.${plural};

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.${plural}.persistence.${Entity}Entity;

public record ${Entity}(
        UUID id,
        UUID ownerId,
        String title,
        @Nullable String description,
        ${Entity}Status status,
        @Nullable LocalDate dueDate,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static ${Entity} of(${Entity}Entity entity) {
        return new ${Entity}(
                Objects.requireNonNull(entity.id()),
                entity.ownerId(),
                entity.title(),
                entity.description(),
                ${Entity}Status.fromValue(entity.status()).orElseThrow(),
                entity.dueDate(),
                entity.version(),
                Objects.requireNonNull(entity.createdAt()),
                Objects.requireNonNull(entity.updatedAt()));
    }
}
