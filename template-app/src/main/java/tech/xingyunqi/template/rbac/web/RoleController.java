package tech.xingyunqi.template.rbac.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.rbac.RoleCatalog;

/** 约定 §11.3 角色与权限码。 */
@RestController
@Tag(name = "roles")
@ConditionalOnText("app.auth.signing-key")
public class RoleController {

    /** 约定 §11.4 {@code Role}。 */
    public record RoleResponse(String code, String name, List<String> permissions) {}

    /** 权限码。 */
    public record PermissionResponse(String code) {}

    private final RoleCatalog catalog;

    public RoleController(RoleCatalog catalog) {
        this.catalog = catalog;
    }

    @PreAuthorize("hasAuthority('role:read')")
    @Operation(operationId = "listRoles")
    @GetMapping("/roles")
    public List<RoleResponse> listRoles() {
        return catalog.roles().stream()
                .map(role -> new RoleResponse(role.code(), role.name(), role.permissions()))
                .toList();
    }

    @PreAuthorize("hasAuthority('role:read')")
    @Operation(operationId = "listPermissions")
    @GetMapping("/permissions")
    public List<PermissionResponse> listPermissions() {
        return catalog.permissions().stream().map(PermissionResponse::new).toList();
    }
}
