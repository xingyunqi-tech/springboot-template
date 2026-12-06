package tech.xingyunqi.template.users.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.audit.Audited;
import tech.xingyunqi.template.audit.web.AuditResource;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.json.Normalize;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.security.RequireRecentLogin;
import tech.xingyunqi.template.users.Passwords;
import tech.xingyunqi.template.users.UserDeletion;
import tech.xingyunqi.template.users.UserService;

/** 约定 §11.2 当前用户。 */
@RestController
@RequestMapping("/me")
@Tag(name = "me")
@ConditionalOnText("app.auth.signing-key")
public class MeController {

    public record UpdateMeRequest(
            @Nullable @CodePointLength(max = 64) String displayName,
            @Nullable UUID avatarFileId) {}

    public record ChangePasswordRequest(
            @Nullable String currentPassword,

            @NotNull @CodePointLength(min = Passwords.MIN, max = Passwords.MAX)
            String newPassword) {}

    public record BindPhoneRequest(
            @NotBlank @Pattern(regexp = Normalize.E164) String phone,
            @NotBlank String code) {

        public BindPhoneRequest {
            phone = Normalize.phone(phone);
        }
    }

    public record BindPhoneWithWechatRequest(@NotBlank String code) {}

    private final UserService users;
    private final UserDeletion deletion;

    public MeController(UserService users, UserDeletion deletion) {
        this.users = users;
        this.deletion = deletion;
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "getMe")
    @GetMapping
    public UserResponse getMe() {
        return UserResponse.of(users.get(CurrentUser.require().id()));
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "updateMe")
    @PatchMapping
    public UserResponse updateMe(@Valid @RequestBody UpdateMeRequest body) {
        return UserResponse.of(
                users.updateProfile(CurrentUser.require().id(), body.displayName(), body.avatarFileId()));
    }

    @PreAuthorize("isAuthenticated()")
    @RequireRecentLogin
    @Audited(action = "user.delete", resourceType = "user")
    @Operation(operationId = "deleteMe")
    @DeleteMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void deleteMe() {
        UUID id = CurrentUser.require().id();
        AuditResource.set(id);
        deletion.delete(id);
    }

    @PreAuthorize("isAuthenticated()")
    @Audited(action = "user.password.change", resourceType = "user")
    @Operation(operationId = "changePassword")
    @PutMapping("/password")
    public void changePassword(@Valid @RequestBody ChangePasswordRequest body) {
        AuthenticatedUser user = CurrentUser.require();
        AuditResource.set(user.id());
        users.changePassword(user, body.currentPassword(), body.newPassword());
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "bindPhone")
    @PutMapping("/phone")
    public UserResponse bindPhone(@Valid @RequestBody BindPhoneRequest body) {
        return UserResponse.of(users.bindPhone(CurrentUser.require().id(), body.phone(), body.code()));
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "bindPhoneWithWechat")
    @PutMapping("/phone/wechat")
    public UserResponse bindPhoneWithWechat(@Valid @RequestBody BindPhoneWithWechatRequest body) {
        return UserResponse.of(users.bindPhoneWithWechat(CurrentUser.require().id(), body.code()));
    }
}
