package tech.xingyunqi.template.platform.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;

/** 约定 §3 页码分页参数。 */
public record PageQuery(
        @Nullable @Min(1) Integer page,
        @Nullable @Min(1) @Max(100) Integer pageSize) {

    public static final int DEFAULT_PAGE_SIZE = 20;

    public int pageOrDefault() {
        return page == null ? 1 : page;
    }

    public int pageSizeOrDefault() {
        return pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
    }

    public long offset() {
        return (long) (pageOrDefault() - 1) * pageSizeOrDefault();
    }
}
