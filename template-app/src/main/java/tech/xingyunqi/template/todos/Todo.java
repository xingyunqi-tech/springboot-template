package tech.xingyunqi.template.todos;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.todos.persistence.TodoEntity;

public record Todo(
        UUID id,
        UUID ownerId,
        String title,
        @Nullable String description,
        TodoStatus status,
        @Nullable LocalDate dueDate,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static Todo of(TodoEntity entity) {
        return new Todo(
                Objects.requireNonNull(entity.id()),
                entity.ownerId(),
                entity.title(),
                entity.description(),
                TodoStatus.fromValue(entity.status()).orElseThrow(),
                entity.dueDate(),
                entity.version(),
                Objects.requireNonNull(entity.createdAt()),
                Objects.requireNonNull(entity.updatedAt()));
    }
}
