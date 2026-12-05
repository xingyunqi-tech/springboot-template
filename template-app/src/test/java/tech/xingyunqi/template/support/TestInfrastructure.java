package tech.xingyunqi.template.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** 测试共用的 Postgres 与 Redis 容器；每个 Spring 上下文使用从模板库克隆的独立数据库。 */
public final class TestInfrastructure {

    public static final String POSTGRES_IMAGE = "postgres:18.6-alpine";
    public static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    static final String TEMPLATE = "template_base";

    private static final AtomicInteger CLONES = new AtomicInteger();
    private static @Nullable PostgreSQLContainer postgres;
    private static @Nullable GenericContainer<?> redis;

    private TestInfrastructure() {}

    public static synchronized PostgreSQLContainer postgres() {
        PostgreSQLContainer current = postgres;
        if (current == null) {
            current = new PostgreSQLContainer(
                    DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"));
            current.start();
            postgres = current;
            execute(current, "create database " + TEMPLATE);
        }
        return current;
    }

    public static synchronized String redisUrl() {
        GenericContainer<?> current = redis;
        if (current == null) {
            current = new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE)).withExposedPorts(6379);
            current.start();
            redis = current;
        }
        return "redis://" + current.getHost() + ":" + current.getMappedPort(6379);
    }

    /** libpq URI，供 {@code DATABASE_URL} 使用。 */
    public static String databaseUrl(String database) {
        PostgreSQLContainer container = postgres();
        return "postgresql://" + container.getUsername() + ":" + container.getPassword() + "@" + container.getHost()
                + ":" + container.getMappedPort(5432) + "/" + database;
    }

    /** 从模板库克隆一个新库并返回库名。 */
    public static synchronized String cloneDatabase() {
        PostgreSQLContainer container = postgres();
        String name = "ctx_" + CLONES.incrementAndGet();
        execute(container, "create database " + name + " template " + TEMPLATE);
        return name;
    }

    private static void execute(PostgreSQLContainer container, String sql) {
        try (Connection connection = DriverManager.getConnection(
                        container.getJdbcUrl(), container.getUsername(), container.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
