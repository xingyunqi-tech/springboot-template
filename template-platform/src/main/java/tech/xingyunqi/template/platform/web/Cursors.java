package tech.xingyunqi.template.platform.web;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import tech.xingyunqi.template.platform.error.ValidationException;

/** 游标为 base64url 编码的 {@code (排序键, id)}；无法解析时 422 {@code query.cursor}。 */
public final class Cursors {

    public record Position(String key, UUID id) {}

    private Cursors() {}

    public static String encode(String key, UUID id) {
        byte[] bytes = (id + "|" + key).getBytes(StandardCharsets.UTF_8);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static Position decode(String cursor) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int separator = text.indexOf('|');
            if (separator != 36) {
                throw invalid();
            }
            return new Position(text.substring(separator + 1), UUID.fromString(text.substring(0, separator)));
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    private static ValidationException invalid() {
        return ValidationException.of("query.cursor", "format");
    }
}
