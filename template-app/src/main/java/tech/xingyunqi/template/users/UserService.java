package tech.xingyunqi.template.users;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.sessions.SessionUser;
import tech.xingyunqi.template.sessions.SessionUsers;
import tech.xingyunqi.template.users.persistence.UserEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityRepository;
import tech.xingyunqi.template.users.persistence.UserRepository;
import tech.xingyunqi.template.users.persistence.UserRoleEntity;

/** 用户读取与创建；新用户只有 {@code user} 角色（约定 §5.5）。只返回未删除的用户。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class UserService implements SessionUsers {

    static final String ACTIVE = "active";

    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final Clock clock;

    public UserService(UserRepository users, UserIdentityRepository identities, Clock clock) {
        this.users = users;
        this.identities = identities;
        this.clock = clock;
    }

    public Optional<UserAccount> findByEmail(String email) {
        return users.findByEmailAndDeletedAtIsNull(email).map(UserService::account);
    }

    public Optional<UserAccount> findByPhone(String phone) {
        return users.findByPhoneAndDeletedAtIsNull(phone).map(UserService::account);
    }

    public Optional<UserAccount> findById(UUID id) {
        return users.findByIdAndDeletedAtIsNull(id).map(UserService::account);
    }

    @Override
    public Optional<SessionUser> find(UUID userId) {
        return findById(userId).map(UserAccount::sessionUser);
    }

    public User get(UUID id) {
        return users.findByIdAndDeletedAtIsNull(id)
                .map(UserService::view)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    /** 邮箱已被未删除的用户占用时 409 {@code user.emailTaken}。 */
    @Transactional
    public UserAccount createWithEmail(String email, String passwordHash, @Nullable String displayName) {
        users.lock("email:" + email);
        if (users.existsByEmailAndDeletedAtIsNull(email)) {
            throw new AppException(ErrorCode.USER_EMAIL_TAKEN);
        }
        return account(users.save(newUser(email, null, passwordHash, displayName)));
    }

    /** 短信登录：手机号未注册时创建无密码账号。 */
    @Transactional
    public UserAccount findOrCreateByPhone(String phone) {
        users.lock("phone:" + phone);
        return findByPhone(phone).orElseGet(() -> account(users.save(newUser(null, phone, null, null))));
    }

    /**
     * 第三方登录（约定 §11.1）：微信先按 unionid 再按 {@code (provider, openid)} 查找，命中后回填 unionid；均未命中时创建无凭据账号。
     *
     * @param sharesUnionId {@code wechat_miniapp} 与 {@code wechat_app} 经 unionid 共用账号
     */
    @Transactional
    public UserAccount findOrCreateByIdentity(
            String provider, String subject, @Nullable String unionId, boolean sharesUnionId) {
        boolean byUnion = sharesUnionId && unionId != null;
        if (byUnion) {
            users.lock("union:" + unionId);
        }
        users.lock("identity:" + provider + ":" + subject);
        Optional<UserIdentityEntity> own = identities.findByProviderAndSubject(provider, subject);
        Optional<UserIdentityEntity> linked =
                byUnion ? identities.findWechatByUnionId(Objects.requireNonNull(unionId)) : Optional.empty();
        Optional<UUID> userId = linked.or(() -> own).map(UserIdentityEntity::userId);
        UserAccount resolved;
        if (userId.isPresent()) {
            Optional<UserAccount> account = findById(userId.get());
            if (account.isEmpty()) {
                identities.deleteByUserId(userId.get());
                return findOrCreateByIdentity(provider, subject, unionId, sharesUnionId);
            }
            resolved = account.get();
        } else {
            resolved = account(users.save(newUser(null, null, null, null)));
        }
        if (own.isEmpty()) {
            identities.save(new UserIdentityEntity(null, resolved.id(), provider, subject, unionId, null));
        } else if (unionId != null
                && own.get().unionId() == null
                && linked.filter(found -> found.provider().equals(provider)).isEmpty()) {
            UserIdentityEntity found = own.get();
            identities.save(new UserIdentityEntity(
                    found.id(), found.userId(), found.provider(), found.subject(), unionId, found.createdAt()));
        }
        return resolved;
    }

    @Transactional
    public void markEmailVerified(UUID id) {
        users.markEmailVerified(id, now());
    }

    @Transactional
    public void updatePassword(UUID id, String passwordHash) {
        if (users.updatePassword(id, passwordHash, now()) == 0) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
    }

    private static UserEntity newUser(
            @Nullable String email,
            @Nullable String phone,
            @Nullable String passwordHash,
            @Nullable String displayName) {
        return new UserEntity(
                null,
                email,
                null,
                phone,
                passwordHash,
                displayName,
                null,
                ACTIVE,
                Set.of(new UserRoleEntity(Role.USER.code())),
                null,
                null,
                null,
                null,
                null);
    }

    static UserAccount account(UserEntity user) {
        return new UserAccount(
                Objects.requireNonNull(user.id()),
                user.email(),
                user.phone(),
                user.passwordHash(),
                user.emailVerifiedAt() != null,
                ACTIVE.equals(user.status()),
                roles(user));
    }

    static User view(UserEntity user) {
        return new User(
                Objects.requireNonNull(user.id()),
                user.email(),
                user.emailVerifiedAt() != null,
                user.phone(),
                user.displayName(),
                null,
                user.status(),
                roles(user).stream()
                        .sorted(Comparator.naturalOrder())
                        .map(Role::code)
                        .toList(),
                user.passwordHash() != null,
                Objects.requireNonNull(user.createdAt()),
                Objects.requireNonNull(user.updatedAt()));
    }

    private static Set<Role> roles(UserEntity user) {
        return user.roles().stream()
                .map(role -> Role.fromCode(role.role()))
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
