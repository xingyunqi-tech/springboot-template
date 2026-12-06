package tech.xingyunqi.template.todos.web;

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
import tech.xingyunqi.template.todos.Todo;
import tech.xingyunqi.template.todos.TodoPermissions;
import tech.xingyunqi.template.todos.TodoService;
import tech.xingyunqi.template.todos.TodoStatus;

/** todos 的 CRUD：本人的记录只需登录，他人的记录需要 {@code todo:read} / {@code todo:write}。 */
@RestController
@RequestMapping("/todos")
@Tag(name = "todos")
public class TodoController {

    private final TodoService todos;

    public TodoController(TodoService todos) {
        this.todos = todos;
    }

    /** {@code ownerId} 缺省为本人；{@code sort} 可用 {@code createdAt}、{@code dueDate}、{@code title}。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "listTodos")
    @GetMapping
    public PageResponse<TodoResponse> listTodos(
            @Valid PageQuery page,
            @RequestParam(required = false) @Nullable UUID ownerId,
            @RequestParam(required = false) @Nullable String status,
            @RequestParam(required = false) @Nullable String sort) {
        TodoService.Actor actor = actor();
        List<TodoService.Order> orders = SortSpec.parse(sort, TodoService.SORT_FIELDS, "-createdAt").orders().stream()
                .map(order -> new TodoService.Order(order.field(), order.descending()))
                .toList();
        TodoService.TodoPage found = todos.list(
                actor,
                Objects.requireNonNullElse(ownerId, actor.id()),
                status == null ? null : parseStatus(status),
                orders,
                page.pageOrDefault(),
                page.pageSizeOrDefault());
        return PageResponse.of(found.items().stream().map(TodoResponse::of).toList(), found.total(), page);
    }

    /** 本人的 todos，按创建时间倒序。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "scrollTodos")
    @GetMapping("/scroll")
    public CursorResponse<TodoResponse> scrollTodos(@Valid CursorQuery query) {
        int limit = query.limitOrDefault();
        List<Todo> found = todos.scroll(CurrentUser.require().id(), after(query.position()), limit + 1);
        List<TodoResponse> items =
                found.stream().limit(limit).map(TodoResponse::of).toList();
        String next = null;
        if (found.size() > limit) {
            TodoResponse last = items.getLast();
            next = Cursors.encode(last.createdAt().toString(), last.id());
        }
        return new CursorResponse<>(items, next);
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "createTodo")
    @Idempotent
    @Audited(action = "todo.create", resourceType = "todo")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TodoResponse createTodo(@Valid @RequestBody CreateTodoRequest request) {
        Todo created = todos.create(
                CurrentUser.require().id(),
                new TodoService.Draft(request.title(), request.description(), request.dueDate()));
        AuditResource.set(created.id());
        return TodoResponse.of(created);
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "getTodo")
    @GetMapping("/{id}")
    public TodoResponse getTodo(@PathVariable UUID id) {
        return TodoResponse.of(todos.get(actor(), id));
    }

    /** {@code version} 与当前版本不一致时 409 {@code common.conflict}。 */
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "updateTodo")
    @Audited(action = "todo.update", resourceType = "todo")
    @PutMapping("/{id}")
    public TodoResponse updateTodo(@PathVariable UUID id, @Valid @RequestBody UpdateTodoRequest request) {
        return TodoResponse.of(todos.update(
                actor(),
                id,
                new TodoService.Changes(
                        request.title(),
                        request.description(),
                        request.status(),
                        request.dueDate(),
                        request.version())));
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "deleteTodo")
    @Audited(action = "todo.delete", resourceType = "todo")
    @DeleteMapping("/{id}")
    public void deleteTodo(@PathVariable UUID id) {
        todos.delete(actor(), id);
    }

    private static TodoService.Actor actor() {
        AuthenticatedUser user = CurrentUser.require();
        return new TodoService.Actor(
                user.id(),
                CurrentUser.hasAuthority(TodoPermissions.READ),
                CurrentUser.hasAuthority(TodoPermissions.WRITE));
    }

    private static TodoStatus parseStatus(String status) {
        return TodoStatus.fromValue(status).orElseThrow(() -> ValidationException.of("query.status", "enum"));
    }

    private static TodoService.@Nullable Position after(Cursors.@Nullable Position position) {
        if (position == null) {
            return null;
        }
        try {
            return new TodoService.Position(Instant.parse(position.key()), position.id());
        } catch (DateTimeParseException e) {
            throw ValidationException.of("query.cursor", "format");
        }
    }
}
