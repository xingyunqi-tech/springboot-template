package tech.xingyunqi.template.platform.security;

import java.util.List;
import java.util.Set;

/** 约定 §5.5 平台权限码与服务私有权限码的声明。 */
public final class Permissions {

    public static final String USER_READ = "user:read";
    public static final String USER_WRITE = "user:write";
    public static final String ROLE_READ = "role:read";
    public static final String ROLE_WRITE = "role:write";
    public static final String AUDIT_READ = "audit:read";

    public static final List<String> PLATFORM = List.of(USER_READ, USER_WRITE, ROLE_READ, ROLE_WRITE, AUDIT_READ);

    /** 服务私有权限码及授予的角色；{@code admin} 总是拥有。 */
    public record Grant(String code, Set<Role> roles) {

        public Grant {
            if (!code.matches("^[a-z][a-z0-9_-]*:[a-z][a-z0-9_-]*$")) {
                throw new IllegalArgumentException("Permission code must look like <resource>:<action>; got " + code);
            }
            roles = Set.copyOf(roles);
        }
    }

    /** 由各模块提供 bean 声明私有权限码。 */
    @FunctionalInterface
    public interface Contributor {
        List<Grant> permissions();
    }

    private Permissions() {}
}
