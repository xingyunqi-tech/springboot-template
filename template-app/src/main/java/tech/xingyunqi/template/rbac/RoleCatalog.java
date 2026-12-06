package tech.xingyunqi.template.rbac;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.PermissionRegistry;
import tech.xingyunqi.template.platform.security.Role;

/** 约定 §11.3 {@code listRoles} / {@code listPermissions}：本服务的角色与权限码。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class RoleCatalog {

    /** 约定 §11.4 {@code Role}。 */
    public record RoleView(String code, String name, List<String> permissions) {}

    private final PermissionRegistry permissions;
    private final MessageSource messages;

    public RoleCatalog(PermissionRegistry permissions, MessageSource messages) {
        this.permissions = permissions;
        this.messages = messages;
    }

    public List<RoleView> roles() {
        return Arrays.stream(Role.values())
                .map(role -> new RoleView(
                        role.code(),
                        Objects.requireNonNullElse(
                                messages.getMessage(
                                        "role." + role.code(), null, role.code(), LocaleContextHolder.getLocale()),
                                role.code()),
                        permissions.permissionsOf(role)))
                .toList();
    }

    public List<String> permissions() {
        return permissions.codes();
    }
}
