package tech.xingyunqi.template.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DatabaseUrlTest {

    @Test
    void convertsLibpqUriToJdbcUrlAndCredentials() {
        DatabaseUrl url = DatabaseUrl.parse("postgresql://app:s%40cret@db.internal:5432/app?sslmode=disable");
        assertThat(url.jdbcUrl()).isEqualTo("jdbc:postgresql://db.internal:5432/app?sslmode=disable");
        assertThat(url.username()).isEqualTo("app");
        assertThat(url.password()).isEqualTo("s@cret");
    }

    @Test
    void acceptsUnderscoreHostsMultipleHostsIpv6AndMissingHost() {
        assertThat(DatabaseUrl.parse("postgres://u@my_db/app").jdbcUrl()).isEqualTo("jdbc:postgresql://my_db/app");
        assertThat(DatabaseUrl.parse("postgresql://h1:5432,h2:5433/app").jdbcUrl())
                .isEqualTo("jdbc:postgresql://h1:5432,h2:5433/app");
        assertThat(DatabaseUrl.parse("postgresql://[::1]:5432/app").jdbcUrl())
                .isEqualTo("jdbc:postgresql://[::1]:5432/app");
        DatabaseUrl local = DatabaseUrl.parse("postgresql:///app");
        assertThat(local.jdbcUrl()).isEqualTo("jdbc:postgresql:///app");
        assertThat(local.username()).isNull();
        assertThat(local.password()).isNull();
    }

    @Test
    void keepsPlusSignsInCredentials() {
        assertThat(DatabaseUrl.parse("postgresql://u:a+b@h/db").password()).isEqualTo("a+b");
    }

    @Test
    void rejectsOtherSchemesAndEmptyHosts() {
        assertThatThrownBy(() -> DatabaseUrl.parse("mysql://h/db")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DatabaseUrl.parse("postgresql://h1,,h2/db"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
