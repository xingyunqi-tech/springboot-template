package tech.xingyunqi.template.files.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

@Table("files")
public record FileEntity(
        @Id @Nullable UUID id,
        UUID ownerId,
        String purpose,
        String name,
        String storageKey,
        String contentType,
        long size,
        String sha256,
        @CreatedDate @Nullable Instant createdAt,
        @LastModifiedDate @Nullable Instant updatedAt) {}
