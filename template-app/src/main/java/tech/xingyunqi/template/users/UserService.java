package tech.xingyunqi.template.users;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.files.FilePurpose;
import tech.xingyunqi.template.files.FileService;
import tech.xingyunqi.template.integrations.wechat.WechatClient;
import tech.xingyunqi.template.integrations.wechat.WechatProperties;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.ratelimit.RateLimits;
import tech.xingyunqi.template.platform.ratelimit.SharedRules;
import tech.xingyunqi.template.platform.ratelimit.Subjects;
import tech.xingyunqi.template.platform.security.AuthRequirementsInterceptor;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.persistence.UserEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityEntity;
import tech.xingyunqi.template.users.persistence.UserIdentityRepository;
import tech.xingyunqi.template.users.persistence.UserRepository;
import tech.xingyunqi.template.users.persistence.UserRoleEntity;
import tech.xingyunqi.template.verification.SmsCodes;
import tech.xingyunqi.template.verification.SmsScene;

/** 用户读取与创建；新用户只有 {@code user} 角色（约定 §5.5）。只返回未删除的用户。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class UserService {

    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final UserViews views;
    private final SessionService sessions;
    private final FileService files;
    private final SmsCodes smsCodes;
    private final WechatClient wechat;
    private final WechatProperties wechatProperties;
    private final PasswordHashing passwords;
    private final RateLimits rateLimits;
    private final TransactionOperations transactions;
    private final Clock clock;

    @SuppressWarnings("TooManyParameters")
    public UserService(
            UserRepository users,
            UserIdentityRepository identities,
            UserViews views,
            SessionService sessions,
            FileService files,
            SmsCodes smsCodes,
            WechatClient wechat,
            WechatProperties wechatProperties,
            PasswordHashing passwords,
            RateLimits rateLimits,
            TransactionOperations transactions,
            Clock clock) {
        this.users = users;
        this.identities = identities;
        this.views = views;
        this.sessions = sessions;
        this.files = files;
        this.smsCodes = smsCodes;
        this.wechat = wechat;
        this.wechatProperties = wechatProperties;
        this.passwords = passwords;
        this.rateLimits = rateLimits;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Optional<UserAccount> findByEmail(String email) {
        return users.findByEmailAndDeletedAtIsNull(email).map(UserViews::account);
    }

    public Optional<UserAccount> findByPhone(String phone) {
        return users.findByPhoneAndDeletedAtIsNull(phone).map(UserViews::account);
    }

    public Optional<UserAccount> findById(UUID id) {
        return users.findByIdAndDeletedAtIsNull(id).map(UserViews::account);
    }

    public User get(UUID id) {
        return users.findByIdAndDeletedAtIsNull(id)
                .map(views::view)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    /** 邮箱已被未删除的用户占用时 409 {@code user.emailTaken}。 */
    @Transactional
    public UserAccount createWithEmail(String email, String passwordHash, @Nullable String displayName) {
        users.lock("email:" + email);
        if (users.existsByEmailAndDeletedAtIsNull(email)) {
            throw new AppException(ErrorCode.USER_EMAIL_TAKEN);
        }
        return UserViews.account(users.save(newUser(email, null, passwordHash, displayName)));
    }

    /** 短信登录：手机号未注册时创建无密码账号。 */
    @Transactional
    public UserAccount findOrCreateByPhone(String phone) {
        users.lock("phone:" + phone);
        return findByPhone(phone).orElseGet(() -> UserViews.account(users.save(newUser(null, phone, null, null))));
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
            resolved = UserViews.account(users.save(newUser(null, null, null, null)));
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

    /** {@code avatarFileId} 须为本人上传的 {@code avatar} 文件；参数为 null 的字段保持不变。 */
    @Transactional
    public User updateProfile(UUID id, @Nullable String displayName, @Nullable UUID avatarFileId) {
        if (avatarFileId != null) {
            files.requireOwned(id, avatarFileId, FilePurpose.AVATAR, "avatarFileId");
        }
        if (users.updateProfile(id, displayName, avatarFileId, now()) == 0) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        return get(id);
    }

    /** 约定 §11.2：已设置密码时校验 {@code currentPassword}（{@code auth-password-verify} 只对失败计数）；未设置密码时要求近期登录。成功后吊销其他会话。 */
    public void changePassword(AuthenticatedUser current, @Nullable String currentPassword, String newPassword) {
        UserAccount account = findById(current.id()).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        String existing = account.passwordHash();
        if (existing == null) {
            if (current.authTime()
                    .plus(AuthRequirementsInterceptor.RECENT_LOGIN)
                    .isBefore(clock.instant())) {
                throw new AppException(ErrorCode.AUTH_REAUTH_REQUIRED);
            }
        } else {
            if (currentPassword == null) {
                throw ValidationException.of("currentPassword", "required");
            }
            String subject = Subjects.user(current.id());
            rateLimits.ensureAllowed(SharedRules.AUTH_PASSWORD_VERIFY, subject);
            if (!passwords.matches(currentPassword, existing)) {
                rateLimits.recordFailure(SharedRules.AUTH_PASSWORD_VERIFY, subject);
                throw new AppException(ErrorCode.AUTH_PASSWORD_INCORRECT);
            }
            rateLimits.clear(SharedRules.AUTH_PASSWORD_VERIFY, subject);
        }
        String hash = passwords.hash(newPassword);
        transactions.executeWithoutResult(status -> {
            updatePassword(current.id(), hash);
            sessions.revokeOthers(current.id(), UUID.fromString(current.sessionId()));
        });
    }

    /** 约定 §11.2 {@code bindPhone}：校验 {@code bind_phone} 验证码；手机号属于其他账号时 409 {@code user.phoneTaken}。 */
    public User bindPhone(UUID id, String phone, String code) {
        smsCodes.verify(phone, SmsScene.BIND_PHONE, code);
        return Objects.requireNonNull(transactions.execute(status -> assignPhone(id, phone)));
    }

    /** 约定 §11.2 {@code bindPhoneWithWechat}：{@code wechat_miniapp} 未启用 404 {@code auth.providerDisabled}；换取手机号在事务外。 */
    public User bindPhoneWithWechat(UUID id, String code) {
        if (!wechatProperties.miniAppEnabled()) {
            throw new AppException(ErrorCode.AUTH_PROVIDER_DISABLED);
        }
        String phone = wechat.phoneNumber(code);
        return Objects.requireNonNull(transactions.execute(status -> assignPhone(id, phone)));
    }

    private User assignPhone(UUID id, String phone) {
        users.lock("phone:" + phone);
        Optional<UserEntity> owner = users.findByPhoneAndDeletedAtIsNull(phone);
        if (owner.isPresent() && !id.equals(owner.get().id())) {
            throw new AppException(ErrorCode.USER_PHONE_TAKEN);
        }
        if (owner.isEmpty() && users.updatePhone(id, phone, now()) == 0) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        return get(id);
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
                UserViews.ACTIVE,
                Set.of(new UserRoleEntity(Role.USER.code())),
                null,
                null,
                null,
                null,
                null);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
