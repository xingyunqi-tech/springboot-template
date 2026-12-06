package tech.xingyunqi.template.todos;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.todos.persistence.TodoEntity;
import tech.xingyunqi.template.todos.persistence.TodoRepository;

/** todos 的增删改查；他人的记录需要 {@link TodoPermissions}，否则按不存在处理。 */
@Service
public class TodoService {

    /** 可排序字段。 */
    public static final Set<String> SORT_FIELDS = Set.of("createdAt", "dueDate", "title");

    private static final Map<String, String> SORT_PROPERTIES =
            Map.of("createdAt", "createdAt", "dueDate", "dueDate", "title", "title");

    /** 调用者及其对他人记录的读写权限。 */
    public record Actor(UUID id, boolean readsAll, boolean writesAll) {}

    public record Draft(
            String title,
            @Nullable String description,
            @Nullable LocalDate dueDate) {}

    public record Changes(
            String title,
            @Nullable String description,
            TodoStatus status,
            @Nullable LocalDate dueDate,
            long version) {}

    public record Order(String field, boolean descending) {}

    public record TodoPage(List<Todo> items, long total) {}

    /** 游标位置：上一页最后一条的创建时间与 id。 */
    public record Position(Instant createdAt, UUID id) {}

    private final TodoRepository todos;
    private final Clock clock;

    public TodoService(TodoRepository todos, Clock clock) {
        this.todos = todos;
        this.clock = clock;
    }

    @Transactional
    public Todo create(UUID ownerId, Draft draft) {
        return Todo.of(todos.save(new TodoEntity(
                null,
                ownerId,
                draft.title(),
                draft.description(),
                TodoStatus.OPEN.value(),
                draft.dueDate(),
                0,
                null,
                null)));
    }

    public Todo get(Actor actor, UUID id) {
        return Todo.of(find(id, actor.id(), actor.readsAll()));
    }

    /** 列出 {@code ownerId} 的 todos；{@code orders} 的字段须在 {@link #SORT_FIELDS} 内。 */
    public TodoPage list(
            Actor actor, UUID ownerId, @Nullable TodoStatus status, List<Order> orders, int page, int pageSize) {
        if (!ownerId.equals(actor.id()) && !actor.readsAll()) {
            throw new AppException(ErrorCode.FORBIDDEN);
        }
        Sort sort = Sort.by(orders.stream()
                        .map(order -> new Sort.Order(
                                order.descending() ? Sort.Direction.DESC : Sort.Direction.ASC,
                                Objects.requireNonNull(SORT_PROPERTIES.get(order.field())),
                                Sort.NullHandling.NULLS_LAST))
                        .toList())
                .and(Sort.by(Sort.Direction.DESC, "id"));
        PageRequest request = PageRequest.of(page - 1, pageSize, sort);
        Page<TodoEntity> found = status == null
                ? todos.findByOwnerId(ownerId, request)
                : todos.findByOwnerIdAndStatus(ownerId, status.value(), request);
        return new TodoPage(found.getContent().stream().map(Todo::of).toList(), found.getTotalElements());
    }

    /** 调用者本人的 todos，按创建时间倒序；{@code after} 为空时从头开始。 */
    public List<Todo> scroll(UUID ownerId, @Nullable Position after, int limit) {
        List<TodoEntity> found = after == null
                ? todos.firstPage(ownerId, limit)
                : todos.pageAfter(ownerId, after.createdAt(), after.id(), limit);
        return found.stream().map(Todo::of).toList();
    }

    /** {@code changes.version} 与当前版本不一致时 409 {@code common.conflict}，记录已删除时 404。 */
    @Transactional
    public Todo update(Actor actor, UUID id, Changes changes) {
        find(id, actor.id(), actor.writesAll());
        int updated = todos.update(
                id,
                changes.version(),
                changes.title(),
                changes.description(),
                changes.status().value(),
                changes.dueDate(),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        if (updated == 0) {
            throw new AppException(todos.existsById(id) ? ErrorCode.CONFLICT : ErrorCode.NOT_FOUND);
        }
        return Todo.of(todos.findById(id).orElseThrow());
    }

    @Transactional
    public void delete(Actor actor, UUID id) {
        todos.delete(find(id, actor.id(), actor.writesAll()));
    }

    @Transactional
    public void deleteOwnedBy(UUID ownerId) {
        todos.deleteByOwner(ownerId);
    }

    private TodoEntity find(UUID id, UUID actorId, boolean anyOwner) {
        return (anyOwner ? todos.findById(id) : todos.findByIdAndOwnerId(id, actorId))
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
    }
}
