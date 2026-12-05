package tech.xingyunqi.template.platform.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.platform.error.ValidationException;

/** 约定 §3 {@code sort=field,-field2}；字段不在白名单时 422 {@code query.sort}。 */
public record SortSpec(List<Order> orders) {

    public record Order(String field, boolean descending) {}

    public SortSpec {
        orders = List.copyOf(orders);
    }

    public static SortSpec parse(@Nullable String sort, Set<String> allowed, String defaultSort) {
        String text = sort == null || sort.isBlank() ? defaultSort : sort;
        List<Order> orders = new ArrayList<>();
        for (String part : text.split(",", -1)) {
            String item = part.strip();
            boolean descending = item.startsWith("-");
            String field = descending ? item.substring(1) : item;
            if (!allowed.contains(field)
                    || orders.stream().anyMatch(o -> o.field().equals(field))) {
                throw ValidationException.of("query.sort", "enum");
            }
            orders.add(new Order(field, descending));
        }
        return new SortSpec(orders);
    }
}
