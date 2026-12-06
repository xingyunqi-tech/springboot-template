package tech.xingyunqi.template.users;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.files.FileService;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.users.persistence.UserEntity;

/** 约定 §11.4 {@code User}：{@code avatarUrl} 为头像文件的签名地址。 */
@Component
@ConditionalOnText("app.auth.signing-key")
class UserViews {

    static final String ACTIVE = "active";

    private final FileService files;

    UserViews(FileService files) {
        this.files = files;
    }

    User view(UserEntity user) {
        UUID avatar = user.avatarFileId();
        return new User(
                Objects.requireNonNull(user.id()),
                user.email(),
                user.emailVerifiedAt() != null,
                user.phone(),
                user.displayName(),
                avatar == null ? null : files.url(avatar).orElse(null),
                user.status(),
                roles(user).stream()
                        .sorted(Comparator.naturalOrder())
                        .map(Role::code)
                        .toList(),
                user.passwordHash() != null,
                Objects.requireNonNull(user.createdAt()),
                Objects.requireNonNull(user.updatedAt()));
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

    static Set<Role> roles(UserEntity user) {
        return user.roles().stream()
                .map(role -> Role.fromCode(role.role()))
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
    }
}
