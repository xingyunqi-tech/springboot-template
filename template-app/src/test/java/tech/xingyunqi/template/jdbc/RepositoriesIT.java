package tech.xingyunqi.template.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import tech.xingyunqi.template.audit.persistence.AuditLogEntity;
import tech.xingyunqi.template.audit.persistence.AuditLogRepository;
import tech.xingyunqi.template.auth.persistence.OneTimeTokenEntity;
import tech.xingyunqi.template.auth.persistence.OneTimeTokenRepository;
import tech.xingyunqi.template.sessions.persistence.RefreshTokenEntity;
import tech.xingyunqi.template.sessions.persistence.RefreshTokenRepository;
import tech.xingyunqi.template.sessions.persistence.SessionEntity;
import tech.xingyunqi.template.sessions.persistence.SessionRepository;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.users.persistence.UserEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityRepository;
import tech.xingyunqi.template.users.persistence.UserRepository;
import tech.xingyunqi.template.users.persistence.UserRoleEntity;

@AppTest
class RepositoriesIT {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05.123456Z");

    @Autowired
    UserRepository users;

    @Autowired
    UserIdentityRepository identities;

    @Autowired
    SessionRepository sessions;

    @Autowired
    RefreshTokenRepository refreshTokens;

    @Autowired
    OneTimeTokenRepository oneTimeTokens;

    @Autowired
    AuditLogRepository auditLogs;

    @Test
    void assignsUuidV7AndAuditTimestampsOnInsert() {
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UserEntity saved = users.save(user("alice@example.com", Set.of(new UserRoleEntity("admin"))));
        UUID id = Objects.requireNonNull(saved.id());
        assertThat(id.version()).isEqualTo(7);
        assertThat(saved.version()).isZero();
        UserEntity loaded = users.findByIdAndDeletedAtIsNull(id).orElseThrow();
        assertThat(loaded.createdAt()).isNotNull().isAfterOrEqualTo(before).isEqualTo(saved.createdAt());
        assertThat(loaded.updatedAt()).isEqualTo(loaded.createdAt());
        assertThat(loaded.roles()).containsExactly(new UserRoleEntity("admin"));
        assertThat(users.findByEmailAndDeletedAtIsNull("alice@example.com")).isPresent();
    }

    @Test
    void replacesRolesAndRejectsStaleUserSnapshot() {
        UserEntity saved = users.save(user(null, Set.of(new UserRoleEntity("user"))));
        UserEntity promoted = users.save(withRoles(saved, Set.of(new UserRoleEntity("admin"))));
        UserEntity loaded = users.findById(Objects.requireNonNull(saved.id())).orElseThrow();
        assertThat(loaded.roles()).containsExactly(new UserRoleEntity("admin"));
        assertThat(loaded.version()).isEqualTo(1);
        assertThat(loaded.updatedAt()).isEqualTo(promoted.updatedAt()).isAfterOrEqualTo(saved.createdAt());
        assertThatThrownBy(() -> users.save(withRoles(saved, Set.of(new UserRoleEntity("user")))))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void enforcesEmailUniquenessOnlyAmongLiveUsers() {
        UserEntity first = users.save(user("bob@example.com", Set.of()));
        assertThatThrownBy(() -> users.save(user("bob@example.com", Set.of())))
                .isInstanceOf(DuplicateKeyException.class);
        users.save(new UserEntity(
                first.id(),
                first.email(),
                null,
                null,
                null,
                null,
                null,
                "active",
                Set.of(),
                first.createdAt(),
                null,
                NOW,
                null,
                first.version()));
        assertThat(users.save(user("bob@example.com", Set.of())).id()).isNotEqualTo(first.id());
    }

    @Test
    void findsWechatIdentityByUnionIdAcrossApps() {
        UUID userId = newUser();
        identities.save(new UserIdentityEntity(null, userId, "wechat_miniapp", "openid-1", "union-1", null));
        assertThat(identities.findWechatByUnionId("union-1"))
                .get()
                .extracting(UserIdentityEntity::userId)
                .isEqualTo(userId);
        assertThat(identities.findByProviderAndSubject("wechat_miniapp", "openid-1"))
                .isPresent();
        assertThat(identities.deleteByUserId(userId)).isEqualTo(1);
    }

    @Test
    void revokesSessionsSelectively() {
        UUID userId = newUser();
        SessionEntity keep = sessions.save(session(userId));
        SessionEntity other = sessions.save(session(userId));
        SessionEntity third = sessions.save(session(userId));
        assertThat(sessions.findActiveByUserId(userId, NOW)).hasSize(3);
        assertThat(sessions.revoke(Objects.requireNonNull(third.id()), UUID.randomUUID(), NOW))
                .isZero();
        assertThat(sessions.revoke(third.id(), userId, NOW)).isEqualTo(1);
        assertThat(sessions.revokeAllExcept(userId, Objects.requireNonNull(keep.id()), NOW))
                .containsExactly(other.id());
        assertThat(sessions.findActiveByUserId(userId, NOW))
                .extracting(SessionEntity::id)
                .containsExactly(keep.id());
        assertThat(sessions.revokeAll(userId, NOW)).containsExactly(keep.id());
        assertThat(sessions.findActiveByUserId(userId, NOW)).isEmpty();
    }

    @Test
    void locksRefreshTokenByHash() {
        UUID sessionId =
                Objects.requireNonNull(sessions.save(session(newUser())).id());
        byte[] hash = "hash".getBytes(StandardCharsets.UTF_8);
        RefreshTokenEntity token = refreshTokens.save(new RefreshTokenEntity(null, sessionId, hash, null, null, null));
        assertThat(refreshTokens.findByTokenHash(hash))
                .get()
                .extracting(RefreshTokenEntity::id)
                .isEqualTo(token.id());
        assertThat(refreshTokens.lockByTokenHash(hash))
                .get()
                .extracting(RefreshTokenEntity::id)
                .isEqualTo(token.id());
    }

    @Test
    void consumesOneTimeTokenOnlyOnceBeforeExpiry() {
        UUID userId = newUser();
        OneTimeTokenEntity token = oneTimeTokens.save(new OneTimeTokenEntity(
                null, userId, "reset_password", new byte[] {1, 2}, NOW.plus(1, ChronoUnit.HOURS), null, null));
        UUID id = Objects.requireNonNull(token.id());
        assertThat(oneTimeTokens.consume(id, NOW)).isEqualTo(1);
        assertThat(oneTimeTokens.consume(id, NOW)).isZero();
        assertThat(oneTimeTokens.findByTokenHash(new byte[] {1, 2}))
                .get()
                .extracting(OneTimeTokenEntity::usedAt)
                .isEqualTo(NOW);
    }

    @Test
    void storesAuditMetadataAsJsonb() {
        AuditLogEntity saved = auditLogs.save(new AuditLogEntity(
                null, null, "user.login", "user", "u1", "req-1", "127.0.0.1", new Json("{\"a\": 1}"), null));
        assertThat(auditLogs
                        .findById(Objects.requireNonNull(saved.id()))
                        .orElseThrow()
                        .metadata())
                .isEqualTo(new Json("{\"a\": 1}"));
    }

    private UUID newUser() {
        return Objects.requireNonNull(users.save(user(null, Set.of())).id());
    }

    private static UserEntity user(@Nullable String email, Set<UserRoleEntity> roles) {
        return new UserEntity(null, email, null, null, null, null, null, "active", roles, null, null, null, null, null);
    }

    private static UserEntity withRoles(UserEntity user, Set<UserRoleEntity> roles) {
        return new UserEntity(
                user.id(),
                user.email(),
                user.emailVerifiedAt(),
                user.phone(),
                user.passwordHash(),
                user.displayName(),
                user.avatarFileId(),
                user.status(),
                roles,
                user.createdAt(),
                user.updatedAt(),
                user.deletedAt(),
                user.purgedAt(),
                user.version());
    }

    private static SessionEntity session(UUID userId) {
        return new SessionEntity(
                null, userId, "test", "127.0.0.1", NOW, NOW, NOW.plus(30, ChronoUnit.DAYS), null, null);
    }
}
