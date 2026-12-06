package tech.xingyunqi.template.${plural};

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
import tech.xingyunqi.template.${plural}.persistence.${Entity}Entity;
import tech.xingyunqi.template.${plural}.persistence.${Entity}Repository;

/** ${plural} 的增删改查；他人的记录需要 {@link ${Entity}Permissions}，否则按不存在处理。 */
@Service
public class ${Entity}Service {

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
            ${Entity}Status status,
            @Nullable LocalDate dueDate,
            long version) {}

    public record Order(String field, boolean descending) {}

    public record ${Entity}Page(List<${Entity}> items, long total) {}

    /** 游标位置：上一页最后一条的创建时间与 id。 */
    public record Position(Instant createdAt, UUID id) {}

    private final ${Entity}Repository ${plural};
    private final Clock clock;

    public ${Entity}Service(${Entity}Repository ${plural}, Clock clock) {
        this.${plural} = ${plural};
        this.clock = clock;
    }

    @Transactional
    public ${Entity} create(UUID ownerId, Draft draft) {
        return ${Entity}.of(${plural}.save(new ${Entity}Entity(
                null,
                ownerId,
                draft.title(),
                draft.description(),
                ${Entity}Status.OPEN.value(),
                draft.dueDate(),
                0,
                null,
                null)));
    }

    public ${Entity} get(Actor actor, UUID id) {
        return ${Entity}.of(find(id, actor.id(), actor.readsAll()));
    }

    /** 列出 {@code ownerId} 的 ${plural}；{@code orders} 的字段须在 {@link #SORT_FIELDS} 内。 */
    public ${Entity}Page list(
            Actor actor, UUID ownerId, @Nullable ${Entity}Status status, List<Order> orders, int page, int pageSize) {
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
        Page<${Entity}Entity> found = status == null
                ? ${plural}.findByOwnerId(ownerId, request)
                : ${plural}.findByOwnerIdAndStatus(ownerId, status.value(), request);
        return new ${Entity}Page(found.getContent().stream().map(${Entity}::of).toList(), found.getTotalElements());
    }

    /** 调用者本人的 ${plural}，按创建时间倒序；{@code after} 为空时从头开始。 */
    public List<${Entity}> scroll(UUID ownerId, @Nullable Position after, int limit) {
        List<${Entity}Entity> found = after == null
                ? ${plural}.firstPage(ownerId, limit)
                : ${plural}.pageAfter(ownerId, after.createdAt(), after.id(), limit);
        return found.stream().map(${Entity}::of).toList();
    }

    /** {@code changes.version} 与当前版本不一致时 409 {@code common.conflict}，记录已删除时 404。 */
    @Transactional
    public ${Entity} update(Actor actor, UUID id, Changes changes) {
        find(id, actor.id(), actor.writesAll());
        int updated = ${plural}.update(
                id,
                changes.version(),
                changes.title(),
                changes.description(),
                changes.status().value(),
                changes.dueDate(),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        if (updated == 0) {
            throw new AppException(${plural}.existsById(id) ? ErrorCode.CONFLICT : ErrorCode.NOT_FOUND);
        }
        return ${Entity}.of(${plural}.findById(id).orElseThrow());
    }

    @Transactional
    public void delete(Actor actor, UUID id) {
        ${plural}.delete(find(id, actor.id(), actor.writesAll()));
    }

    @Transactional
    public void deleteOwnedBy(UUID ownerId) {
        ${plural}.deleteByOwner(ownerId);
    }

    private ${Entity}Entity find(UUID id, UUID actorId, boolean anyOwner) {
        return (anyOwner ? ${plural}.findById(id) : ${plural}.findByIdAndOwnerId(id, actorId))
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
    }
}
