package tech.xingyunqi.template.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.xingyunqi.template.platform.testapp.TestContainers;

class S3FileStorageIT {

    private S3FileStorage storage() {
        String bucket = "platform-" + UUID.randomUUID().toString().substring(0, 8);
        try (var client = TestContainers.s3Client()) {
            client.createBucket(request -> request.bucket(bucket));
        }
        return new S3FileStorage(new StorageProperties.S3(
                TestContainers.minioEndpoint(),
                "us-east-1",
                bucket,
                TestContainers.minio().getUserName(),
                TestContainers.minio().getPassword(),
                true));
    }

    @Test
    void storesReadsPresignsAndDeletesObjects() throws Exception {
        try (S3FileStorage storage = storage()) {
            byte[] content = "hello s3".getBytes(StandardCharsets.UTF_8);
            storage.put("avatars/a.txt", new ByteArrayInputStream(content), content.length, "text/plain");
            try (InputStream input = storage.open("avatars/a.txt")) {
                assertThat(input.readAllBytes()).isEqualTo(content);
            }
            URI url = storage.presignedGetUrl("avatars/a.txt", Duration.ofMinutes(5))
                    .orElseThrow();
            HttpResponse<byte[]> response = HttpClient.newHttpClient()
                    .send(HttpRequest.newBuilder(url).build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(content);
            storage.delete("avatars/a.txt");
            storage.delete("avatars/a.txt");
            assertThatThrownBy(() -> storage.open("avatars/a.txt")).isInstanceOf(NoSuchFileException.class);
        }
    }

    @Test
    void requiresBucketAndCredentials() {
        assertThatThrownBy(() -> new S3FileStorage(new StorageProperties.S3(null, "us-east-1", null, "a", "b", true)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void wrapsStorageFailuresAsIoExceptions() {
        try (S3FileStorage missingBucket = new S3FileStorage(new StorageProperties.S3(
                TestContainers.minioEndpoint(),
                "us-east-1",
                "missing-bucket",
                TestContainers.minio().getUserName(),
                TestContainers.minio().getPassword(),
                true))) {
            assertThatThrownBy(() -> missingBucket.put(
                            "k", new ByteArrayInputStream(new byte[] {1}), 1, "application/octet-stream"))
                    .isInstanceOf(IOException.class);
        }
    }
}
