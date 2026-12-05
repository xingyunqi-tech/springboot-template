package tech.xingyunqi.template.platform.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;

/** 约定 §3 游标分页参数。 */
public record CursorQuery(
        @Nullable String cursor, @Nullable @Min(1) @Max(100) Integer limit) {

    public static final int DEFAULT_LIMIT = 20;

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }

    public Cursors.@Nullable Position position() {
        return cursor == null || cursor.isEmpty() ? null : Cursors.decode(cursor);
    }
}
