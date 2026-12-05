package tech.xingyunqi.template.platform.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** 约定 §3 游标分页结果；没有下一页时 {@code nextCursor} 为 null。 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record CursorResponse<T>(List<T> items, @Nullable String nextCursor) {

    public CursorResponse {
        items = List.copyOf(items);
    }
}
