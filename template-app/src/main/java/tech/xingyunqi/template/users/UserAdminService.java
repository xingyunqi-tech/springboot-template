package tech.xingyunqi.template.users;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.FieldViolation;
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.persistence.UserEntity;
import tech.xingyunqi.template.users.persistence.UserRepository;
import tech.xingyunqi.template.users.persistence.UserRoleEntity;
import tech.xingyunqi.template.users.persistence.UserSearch;

/** 约定 §11.3 用户管理。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class UserAdminService {

    /** {@code listUsers} 的筛选条件。 */
    public record Filter(
            @Nullable String keyword,
            @Nullable String status,
            @Nullable String role) {}

    /** 排序项。 */
    public record Order(String field, boolean descending) {}

    /** 一页用户与总数。 */
    public record UserPage(List<User> items, long total) {}

    public static final Set<String> SORT_FIELDS = Set.of("createdAt", "email");

    static final Set<String> STATUSES = Set.of(UserViews.ACTIVE, "disabled");
    private static final Map<String, String> SORT_COLUMNS = Map.of("createdAt", "u.created_at", "email", "u.email");

    private final UserRepository users;
    private final UserSearch search;
    private final UserViews views;
    private final LastAdminGuard lastAdmin;
    private final SessionService sessions;
    private final PasswordHashing passwords;
    private final TransactionOperations transactions;
    private final Clock clock;

    UserAdminService(
            UserRepository users,
            UserSearch search,
            UserViews views,
            LastAdminGuard lastAdmin,
            SessionService sessions,
            PasswordHashing passwords,
            TransactionOperations transactions,
            Clock clock) {
        this.users = users;
        this.search = search;
        this.views = views;
        this.lastAdmin = lastAdmin;
        this.sessions = sessions;
        this.passwords = passwords;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** 排序字段为 {@code createdAt} / {@code email}，由调用方校验。 */
    public UserPage list(Filter filter, List<Order> orders, long offset, int limit) {
        if (filter.status() != null && !STATUSES.contains(filter.status())) {
            throw ValidationException.of("query.status", "enum");
        }
        if (filter.role() != null && Role.fromCode(filter.role()).isEmpty()) {
            throw ValidationException.of("query.role", "enum");
        }
        List<String> orderBy = orders.stream()
                .map(order -> Objects.requireNonNull(SORT_COLUMNS.get(order.field()))
                        + (order.descending() ? " DESC NULLS LAST" : " ASC NULLS LAST"))
                .toList();
        String keyword = filter.keyword() == null || filter.keyword().isBlank()
                ? null
                : filter.keyword().strip();
        UserSearch.Page found =
                search.search(new UserSearch.Criteria(keyword, filter.status(), filter.role(), orderBy), offset, limit);
        Map<UUID, UserEntity> loaded = new HashMap<>();
        users.findAllById(found.ids()).forEach(user -> loaded.put(Objects.requireNonNull(user.id()), user));
        List<User> items = found.ids().stream()
                .map(loaded::get)
                .filter(Objects::nonNull)
                .map(views::view)
                .toList();
        return new UserPage(items, found.total());
    }

    /** 邮箱与手机号至少一个；已占用 409；新用户角色为 {@code user}。 */
    public User create(
            @Nullable String email, @Nullable String phone, @Nullable String password, @Nullable String displayName) {
        if (email != null && email.isBlank()) {
            throw ValidationException.of("email", "email");
        }
        if (phone != null && phone.isBlank()) {
            throw ValidationException.of("phone", "pattern");
        }
        if (email == null && phone == null) {
            throw new ValidationException(
                    List.of(FieldViolation.of("email", "required"), FieldViolation.of("phone", "required")));
        }
        String hash = password == null ? null : passwords.hash(password);
        return Objects.requireNonNull(transactions.execute(status -> {
            if (email != null) {
                users.lock("email:" + email);
                if (users.existsByEmailAndDeletedAtIsNull(email)) {
                    throw new AppException(ErrorCode.USER_EMAIL_TAKEN);
                }
            }
            if (phone != null) {
                users.lock("phone:" + phone);
                if (users.existsByPhoneAndDeletedAtIsNull(phone)) {
                    throw new AppException(ErrorCode.USER_PHONE_TAKEN);
                }
            }
            return views.view(users.save(new UserEntity(
                    null,
                    email,
                    null,
                    phone,
                    hash,
                    displayName,
                    null,
                    UserViews.ACTIVE,
                    Set.of(new UserRoleEntity(Role.USER.code())),
                    null,
                    null,
                    null,
                    null,
                    null)));
        }));
    }

    public User get(UUID id) {
        return views.view(load(id));
    }

    /** 禁用时检查 {@code role.lastAdmin} 并吊销其全部会话；参数为 null 的字段保持不变。 */
    @Transactional
    public User update(UUID id, @Nullable String displayName, @Nullable String status) {
        if (status != null && !STATUSES.contains(status)) {
            throw ValidationException.of("status", "enum");
        }
        UserEntity user = load(id);
        Instant now = now();
        if (displayName != null) {
            users.updateProfile(id, displayName, null, now);
        }
        if (status != null && !status.equals(user.status())) {
            if (!UserViews.ACTIVE.equals(status)) {
                lastAdmin.ensureNotLastActiveAdmin(id);
                sessions.revokeAll(id);
            }
            users.updateStatus(id, status, now);
        }
        return get(id);
    }

    /** 必须包含 {@code user}（422 {@code contains}）；未知角色 422 {@code exists}；移除最后一个可用 admin 409；吊销其全部会话。 */
    @Transactional
    public User setRoles(UUID id, List<String> codes) {
        Set<Role> roles = new LinkedHashSet<>();
        List<String> unknown = new ArrayList<>();
        for (String code : codes) {
            Role.fromCode(code).ifPresentOrElse(roles::add, () -> unknown.add(code));
        }
        if (!unknown.isEmpty()) {
            throw ValidationException.of("roles", "exists");
        }
        if (!roles.contains(Role.USER)) {
            throw ValidationException.of("roles", "contains", Map.of("value", Role.USER.code()));
        }
        UserEntity user = load(id);
        if (UserViews.roles(user).contains(Role.ADMIN) && !roles.contains(Role.ADMIN)) {
            lastAdmin.ensureNotLastActiveAdmin(id);
        }
        users.deleteRoles(id);
        roles.forEach(role -> users.insertRole(id, role.code()));
        users.touch(id, now());
        sessions.revokeAll(id);
        return get(id);
    }

    public boolean hasActiveAdmin() {
        return users.countActiveAdmins() > 0;
    }

    /** seed：邮箱已存在时不修改并返回 false。 */
    public boolean seed(String email, String password, Set<Role> roles) {
        String hash = passwords.hash(password);
        return Boolean.TRUE.equals(transactions.execute(status -> {
            users.lock("email:" + email);
            if (users.existsByEmailAndDeletedAtIsNull(email)) {
                return false;
            }
            Set<UserRoleEntity> entities = new LinkedHashSet<>();
            entities.add(new UserRoleEntity(Role.USER.code()));
            roles.forEach(role -> entities.add(new UserRoleEntity(role.code())));
            users.save(new UserEntity(
                    null,
                    email,
                    now(),
                    null,
                    hash,
                    null,
                    null,
                    UserViews.ACTIVE,
                    entities,
                    null,
                    null,
                    null,
                    null,
                    null));
            return true;
        }));
    }

    private UserEntity load(UUID id) {
        return users.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
