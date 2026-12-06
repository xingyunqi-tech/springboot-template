package tech.xingyunqi.template.users.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.audit.Audited;
import tech.xingyunqi.template.audit.web.AuditResource;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.json.Normalize;
import tech.xingyunqi.template.platform.web.PageQuery;
import tech.xingyunqi.template.platform.web.PageResponse;
import tech.xingyunqi.template.platform.web.SortSpec;
import tech.xingyunqi.template.users.Passwords;
import tech.xingyunqi.template.users.UserAdminService;
import tech.xingyunqi.template.users.UserDeletion;

/** 约定 §11.3 用户管理。 */
@RestController
@RequestMapping("/users")
@Tag(name = "users")
@ConditionalOnText("app.auth.signing-key")
public class AdminUserController {

    public record CreateUserRequest(
            @Nullable @Email @Size(max = 254) String email,
            @Nullable @Pattern(regexp = Normalize.E164) String phone,

            @Nullable @CodePointLength(min = Passwords.MIN, max = Passwords.MAX)
            String password,

            @Nullable @CodePointLength(max = 64) String displayName) {

        public CreateUserRequest {
            email = Normalize.email(email);
            phone = Normalize.phone(phone);
        }
    }

    public record UpdateUserRequest(
            @Nullable @CodePointLength(max = 64) String displayName,
            @Nullable String status) {}

    public record SetUserRolesRequest(@NotNull List<String> roles) {}

    private final UserAdminService users;
    private final UserDeletion deletion;

    public AdminUserController(UserAdminService users, UserDeletion deletion) {
        this.users = users;
        this.deletion = deletion;
    }

    @PreAuthorize("hasAuthority('user:read')")
    @Operation(operationId = "listUsers")
    @GetMapping
    public PageResponse<UserResponse> listUsers(
            @Valid PageQuery page,
            @RequestParam(required = false) @Nullable String keyword,
            @RequestParam(required = false) @Nullable String status,
            @RequestParam(required = false) @Nullable String role,
            @RequestParam(required = false) @Nullable String sort) {
        List<UserAdminService.Order> orders =
                SortSpec.parse(sort, UserAdminService.SORT_FIELDS, "-createdAt").orders().stream()
                        .map(order -> new UserAdminService.Order(order.field(), order.descending()))
                        .toList();
        UserAdminService.UserPage found = users.list(
                new UserAdminService.Filter(keyword, status, role), orders, page.offset(), page.pageSizeOrDefault());
        return PageResponse.of(found.items().stream().map(UserResponse::of).toList(), found.total(), page);
    }

    @PreAuthorize("hasAuthority('user:write')")
    @Audited(action = "user.create", resourceType = "user")
    @Operation(operationId = "createUser")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createUser(@Valid @RequestBody CreateUserRequest body) {
        UserResponse created =
                UserResponse.of(users.create(body.email(), body.phone(), body.password(), body.displayName()));
        AuditResource.set(created.id());
        return created;
    }

    @PreAuthorize("hasAuthority('user:read')")
    @Operation(operationId = "getUser")
    @GetMapping("/{id}")
    public UserResponse getUser(@PathVariable UUID id) {
        return UserResponse.of(users.get(id));
    }

    @PreAuthorize("hasAuthority('user:write')")
    @Audited(action = "user.update", resourceType = "user")
    @Operation(operationId = "updateUser")
    @PatchMapping("/{id}")
    public UserResponse updateUser(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest body) {
        return UserResponse.of(users.update(id, body.displayName(), body.status()));
    }

    @PreAuthorize("hasAuthority('user:write')")
    @Audited(action = "user.delete", resourceType = "user")
    @Operation(operationId = "deleteUser")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void deleteUser(@PathVariable UUID id) {
        deletion.delete(id);
    }

    @PreAuthorize("hasAuthority('role:write')")
    @Audited(action = "user.roles.set", resourceType = "user")
    @Operation(operationId = "setUserRoles")
    @PutMapping("/{id}/roles")
    public UserResponse setUserRoles(@PathVariable UUID id, @Valid @RequestBody SetUserRolesRequest body) {
        return UserResponse.of(users.setRoles(id, body.roles()));
    }
}
