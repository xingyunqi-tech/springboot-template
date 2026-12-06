package tech.xingyunqi.template.${plural}.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.idempotency.Idempotent;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.web.CursorQuery;
import tech.xingyunqi.template.platform.web.CursorResponse;
import tech.xingyunqi.template.platform.web.Cursors;
import tech.xingyunqi.template.platform.web.PageQuery;
import tech.xingyunqi.template.platform.web.PageResponse;
import tech.xingyunqi.template.platform.web.SortSpec;
import tech.xingyunqi.template.${plural}.${Entity};
import tech.xingyunqi.template.${plural}.${Entity}Permissions;
import tech.xingyunqi.template.${plural}.${Entity}Service;
import tech.xingyunqi.template.${plural}.${Entity}Status;

/** ${plural} 的 CRUD：本人的记录只需登录，他人的记录需要 {@code ${name}:read} / {@code ${name}:write}。 */
@RestController
@RequestMapping("/${plural}")
@Tag(name = "${plural}")
public class ${Entity}Controller {

    private final ${Entity}Service ${plural};

    public ${Entity}Controller(${Entity}Service ${plural}) {
        this.${plural} = ${plural};
    }

    /** {@code ownerId} 缺省为本人；{@code sort} 可用 {@code createdAt}、{@code dueDate}、{@code title}。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "list${Plural}")
    @GetMapping
    public PageResponse<${Entity}Response> list${Plural}(
            @Valid PageQuery page,
            @RequestParam(required = false) @Nullable UUID ownerId,
            @RequestParam(required = false) @Nullable String status,
            @RequestParam(required = false) @Nullable String sort) {
        ${Entity}Service.Actor actor = actor();
        List<${Entity}Service.Order> orders = SortSpec.parse(sort, ${Entity}Service.SORT_FIELDS, "-createdAt").orders().stream()
                .map(order -> new ${Entity}Service.Order(order.field(), order.descending()))
                .toList();
        ${Entity}Service.${Entity}Page found = ${plural}.list(
                actor,
                Objects.requireNonNullElse(ownerId, actor.id()),
                status == null ? null : parseStatus(status),
                orders,
                page.pageOrDefault(),
                page.pageSizeOrDefault());
        return PageResponse.of(found.items().stream().map(${Entity}Response::of).toList(), found.total(), page);
    }

    /** 本人的 ${plural}，按创建时间倒序。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "scroll${Plural}")
    @GetMapping("/scroll")
    public CursorResponse<${Entity}Response> scroll${Plural}(@Valid CursorQuery query) {
        int limit = query.limitOrDefault();
        List<${Entity}> found = ${plural}.scroll(CurrentUser.require().id(), after(query.position()), limit + 1);
        List<${Entity}Response> items =
                found.stream().limit(limit).map(${Entity}Response::of).toList();
        String next = null;
        if (found.size() > limit) {
            ${Entity}Response last = items.getLast();
            next = Cursors.encode(last.createdAt().toString(), last.id());
        }
        return new CursorResponse<>(items, next);
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "create${Entity}")
    @Idempotent
    @Audited(action = "${name}.create", resourceType = "${name}")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ${Entity}Response create${Entity}(@Valid @RequestBody Create${Entity}Request request) {
        ${Entity} created = ${plural}.create(
                CurrentUser.require().id(),
                new ${Entity}Service.Draft(request.title(), request.description(), request.dueDate()));
        AuditResource.set(created.id());
        return ${Entity}Response.of(created);
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "get${Entity}")
    @GetMapping("/{id}")
    public ${Entity}Response get${Entity}(@PathVariable UUID id) {
        return ${Entity}Response.of(${plural}.get(actor(), id));
    }

    /** {@code version} 与当前版本不一致时 409 {@code common.conflict}。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "update${Entity}")
    @Audited(action = "${name}.update", resourceType = "${name}")
    @PutMapping("/{id}")
    public ${Entity}Response update${Entity}(@PathVariable UUID id, @Valid @RequestBody Update${Entity}Request request) {
        return ${Entity}Response.of(${plural}.update(
                actor(),
                id,
                new ${Entity}Service.Changes(
                        request.title(),
                        request.description(),
                        request.status(),
                        request.dueDate(),
                        request.version())));
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "delete${Entity}")
    @Audited(action = "${name}.delete", resourceType = "${name}")
    @DeleteMapping("/{id}")
    public void delete${Entity}(@PathVariable UUID id) {
        ${plural}.delete(actor(), id);
    }

    private static ${Entity}Service.Actor actor() {
        AuthenticatedUser user = CurrentUser.require();
        return new ${Entity}Service.Actor(
                user.id(),
                CurrentUser.hasAuthority(${Entity}Permissions.READ),
                CurrentUser.hasAuthority(${Entity}Permissions.WRITE));
    }

    private static ${Entity}Status parseStatus(String status) {
        return ${Entity}Status.fromValue(status).orElseThrow(() -> ValidationException.of("query.status", "enum"));
    }

    private static ${Entity}Service.@Nullable Position after(Cursors.@Nullable Position position) {
        if (position == null) {
            return null;
        }
        try {
            return new ${Entity}Service.Position(Instant.parse(position.key()), position.id());
        } catch (DateTimeParseException e) {
            throw ValidationException.of("query.cursor", "format");
        }
    }
}
