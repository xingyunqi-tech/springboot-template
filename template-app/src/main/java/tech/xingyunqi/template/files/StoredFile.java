package tech.xingyunqi.template.files;

import java.time.Instant;
import java.util.UUID;

/** 约定 §11.4 {@code File}。 */
public record StoredFile(
        UUID id, String name, long size, String contentType, String purpose, String url, Instant createdAt) {}
