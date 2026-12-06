package tech.xingyunqi.template.files.web;

import java.time.Instant;
import java.util.UUID;
import tech.xingyunqi.template.files.StoredFile;

/** 约定 §11.4 {@code File}。 */
public record FileResponse(
        UUID id, String name, long size, String contentType, String purpose, String url, Instant createdAt) {

    public static FileResponse of(StoredFile file) {
        return new FileResponse(
                file.id(), file.name(), file.size(), file.contentType(), file.purpose(), file.url(), file.createdAt());
    }
}
