package tech.xingyunqi.template.platform.web;

import java.util.List;

/** 约定 §3 页码分页结果。 */
public record PageResponse<T>(List<T> items, long total, int page, int pageSize) {

    public PageResponse {
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> of(List<T> items, long total, PageQuery query) {
        return new PageResponse<>(items, total, query.pageOrDefault(), query.pageSizeOrDefault());
    }
}
