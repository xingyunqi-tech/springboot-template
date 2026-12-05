package tech.xingyunqi.template.platform.testapp;

import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** 测试共用的 Redis 与 MinIO 容器。 */
public final class TestContainers {

    public static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    public static final String MINIO_IMAGE = "chainguard/minio:latest";

    private static @Nullable GenericContainer<?> redis;
    private static @Nullable MinIOContainer minio;

    private TestContainers() {}

    public static synchronized String redisUrl() {
        GenericContainer<?> current = redis;
        if (current == null) {
            current = new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE)).withExposedPorts(6379);
            current.start();
            redis = current;
        }
        return "redis://" + current.getHost() + ":" + current.getMappedPort(6379);
    }

    public static StringRedisTemplate redisTemplate(String url) {
        URI uri = URI.create(url);
        LettuceConnectionFactory factory = new LettuceConnectionFactory(uri.getHost(), uri.getPort());
        factory.afterPropertiesSet();
        factory.start();
        StringRedisTemplate template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
        return template;
    }

    public static void close(StringRedisTemplate template) {
        if (template.getConnectionFactory() instanceof LettuceConnectionFactory factory) {
            factory.destroy();
        }
    }

    public static synchronized MinIOContainer minio() {
        MinIOContainer current = minio;
        if (current == null) {
            current = new MinIOContainer(DockerImageName.parse(MINIO_IMAGE).asCompatibleSubstituteFor("minio/minio"));
            current.start();
            minio = current;
        }
        return current;
    }

    public static String minioEndpoint() {
        return "http://127.0.0.1:" + minio().getMappedPort(9000);
    }

    public static S3Client s3Client() {
        MinIOContainer container = minio();
        return S3Client.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(URI.create(minioEndpoint()))
                .forcePathStyle(true)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(container.getUserName(), container.getPassword())))
                .build();
    }
}
