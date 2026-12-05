package tech.xingyunqi.template.audit.persistence;

import java.util.UUID;
import org.springframework.data.repository.ListCrudRepository;

public interface AuditLogRepository extends ListCrudRepository<AuditLogEntity, UUID> {}
