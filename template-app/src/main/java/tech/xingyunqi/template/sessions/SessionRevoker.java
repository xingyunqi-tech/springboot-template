package tech.xingyunqi.template.sessions;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthProperties;
import tech.xingyunqi.template.platform.security.RevocationStore;

/** 约定 §5.1 吊销键：在事务提交后写入（无事务时立即写入），TTL 为 {@code AUTH_ACCESS_TTL} + 60 秒；提交后写入失败只记录错误。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class SessionRevoker {

    private static final Logger LOG = LoggerFactory.getLogger(SessionRevoker.class);

    private final RevocationStore store;
    private final AuthProperties properties;

    public SessionRevoker(RevocationStore store, AuthProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    public void revokeAfterCommit(Collection<UUID> sessionIds) {
        if (sessionIds.isEmpty()) {
            return;
        }
        List<UUID> ids = List.copyOf(sessionIds);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        write(ids);
                    } catch (RuntimeException e) {
                        LOG.error("Writing revocation keys failed for sessions {}", ids, e);
                    }
                }
            });
        } else {
            write(ids);
        }
    }

    private void write(List<UUID> ids) {
        ids.forEach(id -> store.revoke(id.toString(), properties.revocationTtl()));
    }
}
