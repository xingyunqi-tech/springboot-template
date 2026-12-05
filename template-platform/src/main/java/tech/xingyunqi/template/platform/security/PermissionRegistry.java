package tech.xingyunqi.template.platform.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 本服务的权限码：平台权限码只授予 {@code admin}，私有权限码按声明授予，{@code admin} 拥有全部。 */
public final class PermissionRegistry {

    private final Map<String, Set<Role>> grants;
    private final List<String> order;

    public PermissionRegistry(Collection<Permissions.Contributor> contributors) {
        Map<String, Set<Role>> all = new LinkedHashMap<>();
        for (String code : Permissions.PLATFORM) {
            all.put(code, EnumSet.of(Role.ADMIN));
        }
        for (Permissions.Contributor contributor : contributors) {
            for (Permissions.Grant grant : contributor.permissions()) {
                if (all.containsKey(grant.code())) {
                    throw new IllegalStateException("Duplicate permission code " + grant.code());
                }
                Set<Role> roles = EnumSet.of(Role.ADMIN);
                roles.addAll(grant.roles());
                all.put(grant.code(), roles);
            }
        }
        this.grants = Map.copyOf(all);
        this.order = List.copyOf(all.keySet());
    }

    public List<String> codes() {
        return order;
    }

    public List<String> permissionsOf(Role role) {
        List<String> codes = new ArrayList<>();
        for (String code : order) {
            if (grants.getOrDefault(code, Set.of()).contains(role)) {
                codes.add(code);
            }
        }
        return codes;
    }

    public Set<String> permissionsOf(Collection<Role> roles) {
        Set<String> codes = new LinkedHashSet<>();
        roles.forEach(role -> codes.addAll(permissionsOf(role)));
        return codes;
    }
}
