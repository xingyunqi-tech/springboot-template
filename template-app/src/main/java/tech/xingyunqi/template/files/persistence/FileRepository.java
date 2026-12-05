package tech.xingyunqi.template.files.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.ListCrudRepository;

public interface FileRepository extends ListCrudRepository<FileEntity, UUID> {

    Optional<FileEntity> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<FileEntity> findByOwnerId(UUID ownerId);
}
