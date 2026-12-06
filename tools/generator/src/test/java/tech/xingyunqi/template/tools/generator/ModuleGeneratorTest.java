package tech.xingyunqi.template.tools.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleGeneratorTest {

    static final Path REPO = Path.of("../..").toAbsolutePath().normalize();

    @TempDir
    Path root;

    final ByteArrayOutputStream output = new ByteArrayOutputStream();
    ModuleGenerator generator;

    @BeforeEach
    void setUp() throws IOException {
        touch(ModuleGenerator.MIGRATIONS + "/common/V1__common.sql");
        touch(ModuleGenerator.MIGRATIONS + "/identity/V2__identity.sql");
        generator = new ModuleGenerator(root, new PrintStream(output, true, StandardCharsets.UTF_8));
    }

    @Test
    void generatingTodoReproducesTheReferenceTodosModule() throws IOException {
        List<Path> written = generator.generate("todo");

        assertThat(written).contains(Path.of(ModuleGenerator.MIGRATIONS + "/common/V3__todos.sql"));
        for (Path file : written) {
            assertThat(Files.readString(root.resolve(file)))
                    .as(file.toString())
                    .isEqualTo(Files.readString(REPO.resolve(file)));
        }
        assertThat(written).hasSize(referenceFiles());
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("Generated module todos");
    }

    @Test
    void derivesPackageEntityTableAndPermissionNames() throws IOException {
        generator.generate("category");

        Path service = root.resolve(ModuleGenerator.MAIN + "categories/CategoryService.java");
        assertThat(Files.readString(service)).contains("package tech.xingyunqi.template.categories;");
        assertThat(Files.readString(root.resolve(ModuleGenerator.MAIN + "categories/CategoryPermissions.java")))
                .contains("\"category:read\"", "\"category:write\"");
        assertThat(Files.readString(root.resolve(ModuleGenerator.MIGRATIONS + "/common/V3__categories.sql")))
                .contains("CREATE TABLE categories (");
        assertThat(Files.exists(root.resolve(ModuleGenerator.TEST + "categories/CategoryIT.java")))
                .isTrue();
    }

    @Test
    void pluralizesNames() {
        assertThat(ModuleGenerator.plural("demo")).isEqualTo("demos");
        assertThat(ModuleGenerator.plural("box")).isEqualTo("boxes");
        assertThat(ModuleGenerator.plural("category")).isEqualTo("categories");
        assertThat(ModuleGenerator.plural("key")).isEqualTo("keys");
        assertThat(ModuleGenerator.plural("branch")).isEqualTo("branches");
    }

    @Test
    void numbersMigrationAfterTheHighestExistingVersion() throws IOException {
        touch(ModuleGenerator.MIGRATIONS + "/common/V7__orders.sql");
        generator.generate("demo");
        assertThat(Files.exists(root.resolve(ModuleGenerator.MIGRATIONS + "/common/V8__demos.sql")))
                .isTrue();
    }

    @Test
    void numbersMigrationAfterDottedAndUnderscoredVersions() throws IOException {
        touch(ModuleGenerator.MIGRATIONS + "/identity/V9_2__keys.sql");
        touch(ModuleGenerator.MIGRATIONS + "/common/V10.1__orders.sql");
        generator.generate("demo");
        assertThat(Files.exists(root.resolve(ModuleGenerator.MIGRATIONS + "/common/V11__demos.sql")))
                .isTrue();
    }

    @Test
    void rejectsKeywordsAndIdentifiersUsedByTheTemplates() {
        for (String name : List.of("class", "new", "enum", "order", "tag", "page", "sort", "service")) {
            assertThatThrownBy(() -> generator.generate(name))
                    .as(name)
                    .isInstanceOf(ModuleGenerator.GeneratorException.class)
                    .hasMessageContaining("clashes");
        }
        assertThat(root.resolve(ModuleGenerator.MAIN)).doesNotExist();
    }

    @Test
    void rejectsNamesThatConflictWithExistingCode() throws IOException {
        Files.createDirectories(root.resolve(ModuleGenerator.MAIN + "rbac/web"));
        Files.writeString(
                root.resolve(ModuleGenerator.MAIN + "rbac/web/RoleController.java"),
                "@RequestMapping(\"/roles\") class RoleController {}");
        assertThatThrownBy(() -> generator.generate("role"))
                .isInstanceOf(ModuleGenerator.GeneratorException.class)
                .hasMessageContaining("RoleController.java")
                .hasMessageContaining("\"/roles\"");

        Files.createDirectories(root.resolve("template-platform/src/main/java/x"));
        Files.writeString(
                root.resolve("template-platform/src/main/java/x/Permissions.java"),
                "String INVOICES = \"invoice:read\";");
        assertThatThrownBy(() -> generator.generate("invoice"))
                .isInstanceOf(ModuleGenerator.GeneratorException.class)
                .hasMessageContaining("\"invoice:read\"");

        Files.writeString(
                root.resolve(ModuleGenerator.MIGRATIONS + "/common/V1__common.sql"), "CREATE TABLE widgets (id uuid);");
        assertThatThrownBy(() -> generator.generate("widget"))
                .isInstanceOf(ModuleGenerator.GeneratorException.class)
                .hasMessageContaining("table widgets");
        assertThat(root.resolve(ModuleGenerator.MIGRATIONS + "/common/V3__widgets.sql"))
                .doesNotExist();
    }

    @Test
    void rejectsInvalidNamesAndExistingModulesWithoutWriting() throws IOException {
        for (String name : List.of("Demo", "my-demo", "1demo", "d")) {
            assertThatThrownBy(() -> generator.generate(name)).isInstanceOf(ModuleGenerator.GeneratorException.class);
        }
        Files.createDirectories(root.resolve(ModuleGenerator.MAIN + "demos"));
        assertThatThrownBy(() -> generator.generate("demo"))
                .isInstanceOf(ModuleGenerator.GeneratorException.class)
                .hasMessageContaining("module already exists");
        assertThat(Files.exists(root.resolve(ModuleGenerator.MIGRATIONS + "/common/V3__demos.sql")))
                .isFalse();
    }

    private void touch(String relative) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
    }

    private static int referenceFiles() throws IOException {
        int count = 1;
        for (String dir : List.of(ModuleGenerator.MAIN + "todos", ModuleGenerator.TEST + "todos")) {
            try (Stream<Path> files = Files.walk(REPO.resolve(dir))) {
                count += (int) files.filter(Files::isRegularFile).count();
            }
        }
        return count;
    }
}
