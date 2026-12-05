package tech.xingyunqi.template.jdbc;

/** {@code jsonb} 列的原文。 */
public record Json(String value) {

    public static final Json EMPTY_OBJECT = new Json("{}");
}
