package tech.xingyunqi.template.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageTest {

    @TempDir
    Path root;

    @Test
    void storesReadsAndDeletesLocalFiles() throws IOException {
        LocalFileStorage storage = new LocalFileStorage(root);
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        storage.put("a/b/c.txt", new ByteArrayInputStream(content), content.length, "text/plain");
        try (InputStream input = storage.open("a/b/c.txt")) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }
        assertThat(storage.presignedGetUrl("a/b/c.txt", Duration.ofMinutes(1))).isEmpty();
        storage.delete("a/b/c.txt");
        storage.delete("a/b/c.txt");
        assertThatThrownBy(() -> storage.open("a/b/c.txt")).isInstanceOf(NoSuchFileException.class);
    }

    @Test
    void rejectsKeysOutsideRoot() {
        LocalFileStorage storage = new LocalFileStorage(root);
        for (String key : new String[] {"../x", "a/../../x", "", "/etc/passwd"}) {
            assertThatThrownBy(() -> storage.open(key)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void signsAndVerifiesFileUrls() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SignedUrls urls = new SignedUrls("0123456789abcdef0123456789abcdef", clock);
        SignedUrls.Signature signature = urls.sign("file-1", Duration.ofMinutes(15));
        assertThat(signature.expires())
                .isEqualTo(clock.instant().plusSeconds(900).getEpochSecond());
        assertThat(urls.verify("file-1", signature.expires(), signature.signature()))
                .isTrue();
        assertThat(urls.verify("file-2", signature.expires(), signature.signature()))
                .isFalse();
        assertThat(urls.verify("file-1", signature.expires() + 1, signature.signature()))
                .isFalse();
        SignedUrls later =
                new SignedUrls("0123456789abcdef0123456789abcdef", Clock.offset(clock, Duration.ofMinutes(16)));
        assertThat(later.verify("file-1", signature.expires(), signature.signature()))
                .isFalse();
        assertThatThrownBy(() -> new SignedUrls("short", clock)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void detectsContentTypesFromMagicBytes() {
        assertThat(ContentTypes.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}))
                .isEqualTo("image/jpeg");
        assertThat(ContentTypes.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .isEqualTo("image/png");
        assertThat(ContentTypes.detect("RIFF0000WEBPVP8 ".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("image/webp");
        assertThat(ContentTypes.detect("GIF89a".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("image/gif");
        assertThat(ContentTypes.detect("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("application/pdf");
        assertThat(ContentTypes.detect("<svg".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo(ContentTypes.OCTET_STREAM);
        assertThat(ContentTypes.detect(new byte[0])).isEqualTo(ContentTypes.OCTET_STREAM);
    }
}
