package tech.xingyunqi.template.todos.persistence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

@Table("todos")
public record TodoEntity(
        @Id @Nullable UUID id,
        UUID ownerId,
        String title,
        @Nullable String description,
        String status,
        @Nullable LocalDate dueDate,
        long version,
        @CreatedDate @Nullable Instant createdAt,
        @LastModifiedDate @Nullable Instant updatedAt) {}
