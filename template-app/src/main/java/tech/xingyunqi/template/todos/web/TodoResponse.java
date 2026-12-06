package tech.xingyunqi.template.todos.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.todos.Todo;
import tech.xingyunqi.template.todos.TodoStatus;

public record TodoResponse(
        UUID id,
        UUID ownerId,
        String title,
        @Nullable String description,
        TodoStatus status,
        @Nullable LocalDate dueDate,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    static TodoResponse of(Todo todo) {
        return new TodoResponse(
                todo.id(),
                todo.ownerId(),
                todo.title(),
                todo.description(),
                todo.status(),
                todo.dueDate(),
                todo.version(),
                todo.createdAt(),
                todo.updatedAt());
    }
}
