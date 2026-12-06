package tech.xingyunqi.template.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.support.AppTest;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.core.util.Separators;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@code /openapi.json} 规范化后与 {@code openapi/openapi.json} 比较；{@code -Dopenapi.update=true} 时覆盖写入。 */
@AppTest
class OpenApiExportIT {

    static final Path EXPORTED = Path.of("..", "openapi", "openapi.json");

    private static final JsonMapper PRETTY = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .defaultPrettyPrinter(new DefaultPrettyPrinter(
                    Separators.createDefaultInstance().withObjectNameValueSpacing(Separators.Spacing.AFTER)))
            .build();

    @Autowired
    MockMvcTester mvc;

    @Test
    void matchesCheckedInDocument() throws IOException {
        MvcTestResult result = mvc.get().uri("/openapi.json").exchange();
        assertThat(result).hasStatusOk();
        JsonNode document = PRETTY.readTree(result.getResponse().getContentAsByteArray());
        assertThat(document.path("openapi").asString()).startsWith("3.");
        String actual = normalize(document);
        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(EXPORTED, actual, StandardCharsets.UTF_8);
        }
        assertThat(Files.exists(EXPORTED))
                .as("%s is missing, run make openapi", EXPORTED)
                .isTrue();
        assertThat(actual)
                .as("openapi/openapi.json is out of date, run make openapi")
                .isEqualTo(Files.readString(EXPORTED, StandardCharsets.UTF_8));
    }

    static String normalize(JsonNode document) {
        return PRETTY.writeValueAsString(sorted(document)) + "\n";
    }

    private static Object sorted(JsonNode node) {
        if (node.isObject()) {
            Map<String, Object> fields = new TreeMap<>();
            node.properties().forEach(entry -> fields.put(entry.getKey(), sorted(entry.getValue())));
            return fields;
        }
        if (node.isArray()) {
            List<Object> items = new ArrayList<>();
            node.forEach(item -> items.add(sorted(item)));
            return items;
        }
        return node;
    }
}
