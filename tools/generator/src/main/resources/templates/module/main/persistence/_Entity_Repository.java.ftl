package tech.xingyunqi.template.${plural}.persistence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.ListPagingAndSortingRepository;

public interface ${Entity}Repository
        extends ListCrudRepository<${Entity}Entity, UUID>, ListPagingAndSortingRepository<${Entity}Entity, UUID> {

    Optional<${Entity}Entity> findByIdAndOwnerId(UUID id, UUID ownerId);

    Page<${Entity}Entity> findByOwnerId(UUID ownerId, Pageable pageable);

    Page<${Entity}Entity> findByOwnerIdAndStatus(UUID ownerId, String status, Pageable pageable);

    @Query("SELECT * FROM ${plural} WHERE owner_id = :ownerId ORDER BY created_at DESC, id DESC LIMIT :limit")
    List<${Entity}Entity> firstPage(UUID ownerId, int limit);

    @Query("SELECT * FROM ${plural} WHERE owner_id = :ownerId AND (created_at, id) < (:createdAt, :id)"
            + " ORDER BY created_at DESC, id DESC LIMIT :limit")
    List<${Entity}Entity> pageAfter(UUID ownerId, Instant createdAt, UUID id, int limit);

    @Modifying
    @Query("UPDATE ${plural} SET title = :title, description = :description, status = :status, due_date = :dueDate,"
            + " version = version + 1, updated_at = :now WHERE id = :id AND version = :version")
    int update(
            UUID id,
            long version,
            String title,
            @Nullable String description,
            String status,
            @Nullable LocalDate dueDate,
            Instant now);

    @Modifying
    @Query("DELETE FROM ${plural} WHERE owner_id = :ownerId")
    int deleteByOwner(UUID ownerId);
}
