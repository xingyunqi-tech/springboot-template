package tech.xingyunqi.template.users;

import java.util.UUID;

/** 发布 {@code user.deleted}（约定 §10，CloudEvents 1.0 JSON，{@code data} 为 {@code {"userId": ...}}）；传输方式由部署替换。 */
public interface UserDeletedPublisher {

    String TYPE = "user.deleted";

    void publish(UUID userId);
}
