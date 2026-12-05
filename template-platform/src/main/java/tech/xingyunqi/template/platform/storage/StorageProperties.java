package tech.xingyunqi.template.platform.storage;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code FILE_STORAGE}、{@code FILES_LOCAL_DIR}、{@code FILES_URL_SECRET}、{@code FILES_URL_TTL} 与 {@code S3_*}。 */
@ConfigurationProperties("app.files")
public record StorageProperties(
        @DefaultValue("local") String storage,
        @DefaultValue("files") String localDir,
        @Nullable String urlSecret,
        @DefaultValue("15m") Duration urlTtl,
        @DefaultValue S3 s3) {

    public StorageProperties {
        if (!storage.equals("local") && !storage.equals("s3")) {
            throw new IllegalArgumentException("FILE_STORAGE must be local or s3; got \"" + storage + "\"");
        }
    }

    public record S3(
            @Nullable String endpoint,
            @DefaultValue("us-east-1") String region,
            @Nullable String bucket,
            @Nullable String accessKeyId,
            @Nullable String secretAccessKey,
            @DefaultValue("true") boolean forcePathStyle) {}
}
