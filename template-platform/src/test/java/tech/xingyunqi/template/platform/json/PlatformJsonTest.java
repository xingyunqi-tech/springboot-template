package tech.xingyunqi.template.platform.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.json.JsonMapper;

class PlatformJsonTest {

    private final JsonMapper json =
            PlatformJsonCustomizer.apply(JsonMapper.builder()).build();

    record Payload(
            int count, boolean flag, String name, @Nullable Instant at) {}

    record Contact(
            @JsonDeserialize(using = EmailDeserializer.class) @Nullable
            String email,

            @JsonDeserialize(using = PhoneDeserializer.class) @Nullable
            String phone) {}

    @Test
    void writesInstantsWithMillisecondsInUtc() {
        assertThat(json.writeValueAsString(new Payload(1, true, "a", Instant.parse("2026-01-02T03:04:05.678901Z"))))
                .contains("\"at\":\"2026-01-02T03:04:05.678Z\"");
        assertThat(Instants.format(Instant.parse("2026-01-02T03:04:05Z"))).isEqualTo("2026-01-02T03:04:05.000Z");
    }

    @Test
    void writesNullFields() {
        assertThat(json.writeValueAsString(new Payload(1, true, "a", null))).contains("\"at\":null");
    }

    @Test
    void readsInstantsWithAnyOffset() {
        Payload payload = json.readValue(
                "{\"count\":1,\"flag\":true,\"name\":\"a\",\"at\":\"2026-01-02T11:04:05+08:00\"}", Payload.class);
        assertThat(payload.at()).isEqualTo(Instant.parse("2026-01-02T03:04:05Z"));
        assertThatThrownBy(() -> json.readValue("{\"at\":\"2026-01-02\"}", Payload.class))
                .isInstanceOf(DatabindException.class);
    }

    @Test
    void rejectsScalarCoercion() {
        assertThatThrownBy(() -> json.readValue("{\"count\":\"1\"}", Payload.class))
                .isInstanceOf(DatabindException.class);
        assertThatThrownBy(() -> json.readValue("{\"count\":1.5}", Payload.class))
                .isInstanceOf(DatabindException.class);
        assertThatThrownBy(() -> json.readValue("{\"flag\":\"true\"}", Payload.class))
                .isInstanceOf(DatabindException.class);
        assertThatThrownBy(() -> json.readValue("{\"name\":12}", Payload.class)).isInstanceOf(DatabindException.class);
        assertThatThrownBy(() -> json.readValue("{\"count\":null}", Payload.class))
                .isInstanceOf(DatabindException.class);
    }

    @Test
    void ignoresUnknownFields() {
        Payload payload =
                json.readValue("{\"count\":2,\"flag\":false,\"name\":\"b\",\"at\":null,\"extra\":1}", Payload.class);
        assertThat(payload.count()).isEqualTo(2);
    }

    @Test
    void normalizesEmailAndPhone() {
        Contact contact =
                json.readValue("{\"email\":\"  Alice@Example.COM \",\"phone\":\"13800000000\"}", Contact.class);
        assertThat(contact.email()).isEqualTo("alice@example.com");
        assertThat(contact.phone()).isEqualTo("+8613800000000");
        assertThat(Normalize.phone("+14155552671")).isEqualTo("+14155552671");
        assertThat(Normalize.email(null)).isNull();
    }
}
