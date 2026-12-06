package tech.xingyunqi.template.tools.generator;

import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 按 {@code todos} 的形态生成模块：{@code NAME} 为小写单数（如 {@code demo}），生成包 {@code demos}、实体 {@code Demo}、表 {@code demos}、权限码
 * {@code demo:read} / {@code demo:write}、common 下版本号顺延的迁移与集成测试。
 */
public final class ModuleGenerator {

    static final String TEMPLATES = "templates/module/";
    static final String PACKAGE_DIR = "tech/xingyunqi/template/";
    static final String MAIN = "template-app/src/main/java/" + PACKAGE_DIR;
    static final String TEST = "template-app/src/test/java/" + PACKAGE_DIR;
    static final String MIGRATIONS = "template-app/src/main/resources/db/migration";
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]{1,30}");
    private static final Pattern VERSION = Pattern.compile("V(\\d+)(?:[._]\\d+)*__.*\\.sql");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{[^}]*}");
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern OPERATION_OR_CODE =
            Pattern.compile("\"(?:[a-z]+[A-Z]\\w*|[a-z0-9]+[:.][a-z]+|/[a-z0-9]+)\"");
    private static final List<String> SOURCES =
            List.of("template-app/src/main/java", "template-platform/src/main/java");
    private static final Set<String> KEYWORDS = Set.of(
            "abstract",
            "assert",
            "boolean",
            "break",
            "byte",
            "case",
            "catch",
            "char",
            "class",
            "const",
            "continue",
            "default",
            "do",
            "double",
            "else",
            "enum",
            "exports",
            "extends",
            "false",
            "final",
            "finally",
            "float",
            "for",
            "goto",
            "if",
            "implements",
            "import",
            "instanceof",
            "int",
            "interface",
            "long",
            "module",
            "native",
            "new",
            "non",
            "null",
            "open",
            "opens",
            "package",
            "permits",
            "private",
            "protected",
            "provides",
            "public",
            "record",
            "requires",
            "return",
            "sealed",
            "short",
            "static",
            "strictfp",
            "super",
            "switch",
            "synchronized",
            "this",
            "throw",
            "throws",
            "to",
            "transient",
            "transitive",
            "true",
            "try",
            "uses",
            "var",
            "void",
            "volatile",
            "when",
            "while",
            "with",
            "yield");

    /** 参数或目标目录不符合要求。 */
    public static final class GeneratorException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        GeneratorException(String message) {
            super(message);
        }
    }

    /** 由 {@code NAME} 派生的名称。 */
    record Names(String name, String entity, String plural, String pluralClass) {

        static Names of(String name) {
            if (!NAME.matcher(name).matches()) {
                throw new GeneratorException("NAME must match " + NAME.pattern() + "; got \"" + name + "\"");
            }
            String plural = ModuleGenerator.plural(name);
            return new Names(name, capitalize(name), plural, capitalize(plural));
        }

        Map<String, Object> model(int version) {
            Map<String, Object> model = new LinkedHashMap<>();
            model.put("name", name);
            model.put("Entity", entity);
            model.put("plural", plural);
            model.put("Plural", pluralClass);
            model.put("version", version);
            return model;
        }

        String path(String template) {
            return template.replace("_Plural_", pluralClass)
                    .replace("_plural_", plural)
                    .replace("_Entity_", entity)
                    .replace("_name_", name);
        }
    }

    private final Path root;
    private final PrintStream out;
    private final Configuration freemarker;

    ModuleGenerator(Path root, PrintStream out) {
        this.root = root;
        this.out = out;
        this.freemarker = new Configuration(Configuration.VERSION_2_3_34);
        freemarker.setClassForTemplateLoading(ModuleGenerator.class, "/");
        freemarker.setDefaultEncoding(StandardCharsets.UTF_8.name());
        freemarker.setInterpolationSyntax(Configuration.DOLLAR_INTERPOLATION_SYNTAX);
        freemarker.setTagSyntax(Configuration.SQUARE_BRACKET_TAG_SYNTAX);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3 || args[1].isBlank()) {
            throw new GeneratorException("usage: make module NAME=<lowercase singular name, e.g. demo>");
        }
        Path root = Path.of(args[0]);
        List<Path> written = new ModuleGenerator(root, System.out).generate(args[1].strip());
        Path list = Path.of(args[2]);
        Files.createDirectories(Objects.requireNonNull(list.toAbsolutePath().getParent()));
        Files.writeString(
                list,
                written.stream()
                        .map(path -> Pattern.quote(
                                root.resolve(path).toAbsolutePath().toString()))
                        .collect(Collectors.joining(",")));
    }

    /** 生成全部文件并返回其相对路径；名称冲突时不写入任何文件，写入失败时删除已写的文件。 */
    List<Path> generate(String name) {
        Names names = Names.of(name);
        List<String> templates = templates();
        Set<String> identifiers = identifiers(templates);
        for (String candidate : List.of(names.name(), names.plural())) {
            if (KEYWORDS.contains(candidate) || identifiers.contains(candidate)) {
                throw new GeneratorException("NAME \"" + name + "\" clashes with a Java keyword or an identifier"
                        + " used by the module templates; choose another name");
            }
        }
        Path mainDir = root.resolve(MAIN + names.plural());
        Path testDir = root.resolve(TEST + names.plural());
        if (Files.exists(mainDir) || Files.exists(testDir)) {
            throw new GeneratorException("module already exists: " + root.relativize(mainDir));
        }
        int version = nextVersion();
        Map<String, Object> model = names.model(version);
        Map<Path, String> files = new LinkedHashMap<>();
        for (String template : templates) {
            Path target;
            if (template.startsWith("main/")) {
                target = mainDir.resolve(names.path(template.substring("main/".length())));
            } else if (template.startsWith("test/")) {
                target = testDir.resolve(names.path(template.substring("test/".length())));
            } else {
                target = root.resolve(MIGRATIONS + "/common/V" + version + "__" + names.plural() + ".sql");
            }
            files.put(target, render(template, model));
        }
        checkConflicts(names, files);
        List<Path> written = new ArrayList<>();
        try {
            for (Map.Entry<Path, String> file : files.entrySet()) {
                write(file.getKey(), file.getValue());
                written.add(file.getKey());
            }
        } catch (UncheckedIOException e) {
            written.forEach(ModuleGenerator::deleteQuietly);
            deleteQuietly(testDir);
            deleteQuietly(mainDir.resolve("web"));
            deleteQuietly(mainDir.resolve("persistence"));
            deleteQuietly(mainDir);
            throw e;
        }
        List<Path> relative = written.stream().map(root::relativize).toList();
        out.println("Generated module " + names.plural() + ":");
        relative.forEach(path -> out.println("  " + path));
        out.println("Next: review the generated fields, then run make openapi and make check.");
        return relative;
    }

    /** 生成的类名、表名、路由、权限码与 operationId 不得与仓库中已有的重复。 */
    private void checkConflicts(Names names, Map<Path, String> files) {
        Set<String> classes = new HashSet<>();
        Set<String> literals = new HashSet<>();
        String generated = String.join("\n", files.values());
        files.keySet().stream()
                .map(path -> Objects.toString(path.getFileName(), ""))
                .filter(file -> file.endsWith(".java") && !file.equals("package-info.java"))
                .forEach(file -> classes.add(file.substring(0, file.length() - ".java".length())));
        Matcher quoted = OPERATION_OR_CODE.matcher(generated);
        while (quoted.find()) {
            String literal = quoted.group();
            if (literal.contains(names.name()) || literal.contains(names.entity())) {
                literals.add(literal);
            }
        }
        List<String> conflicts = new ArrayList<>();
        for (String sources : SOURCES) {
            for (Path file : walk(root.resolve(sources))) {
                String fileName = Objects.toString(file.getFileName(), "");
                if (classes.contains(fileName.replaceFirst("\\.java$", ""))) {
                    conflicts.add("class " + root.relativize(file));
                }
                if (fileName.endsWith(".java")) {
                    String content = read(file);
                    literals.stream()
                            .filter(content::contains)
                            .forEach(literal -> conflicts.add(literal + " in " + root.relativize(file)));
                }
            }
        }
        Pattern table = Pattern.compile(
                "(?i)CREATE\\s+TABLE\\s+(IF\\s+NOT\\s+EXISTS\\s+)?(\\w+\\.)?\"?" + names.plural() + "\"?\\s*\\(");
        for (Path file : walk(root.resolve(MIGRATIONS))) {
            if (table.matcher(read(file)).find()) {
                conflicts.add("table " + names.plural() + " in " + root.relativize(file));
            }
        }
        if (!conflicts.isEmpty()) {
            throw new GeneratorException(
                    "NAME \"" + names.name() + "\" conflicts with existing code: " + String.join("; ", conflicts));
        }
    }

    int nextVersion() {
        int max = 0;
        for (Path path : walk(root.resolve(MIGRATIONS))) {
            Matcher matcher = VERSION.matcher(Objects.toString(path.getFileName(), ""));
            if (matcher.matches()) {
                max = Math.max(max, Integer.parseInt(matcher.group(1)));
            }
        }
        return max + 1;
    }

    private Set<String> identifiers(List<String> templates) {
        Set<String> identifiers = new HashSet<>();
        for (String template : templates) {
            Matcher matcher =
                    IDENTIFIER.matcher(PLACEHOLDER.matcher(source(template)).replaceAll(" "));
            while (matcher.find()) {
                identifiers.add(matcher.group().toLowerCase(Locale.ROOT));
            }
        }
        return identifiers;
    }

    private static List<Path> walk(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.filter(Files::isRegularFile).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 非空目录或已被占用时保留
        }
    }

    private List<String> templates() {
        try (InputStream index = ModuleGenerator.class.getResourceAsStream("/" + TEMPLATES + "files.txt")) {
            if (index == null) {
                throw new IllegalStateException("missing " + TEMPLATES + "files.txt");
            }
            return new String(index.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String source(String template) {
        try (InputStream in = ModuleGenerator.class.getResourceAsStream("/" + TEMPLATES + template + ".ftl")) {
            if (in == null) {
                throw new IllegalStateException("missing template " + template);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String render(String template, Map<String, Object> model) {
        try {
            Template loaded = freemarker.getTemplate(TEMPLATES + template + ".ftl");
            StringWriter writer = new StringWriter();
            loaded.process(model, writer);
            return writer.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (TemplateException e) {
            throw new IllegalStateException("failed to render " + template, e);
        }
    }

    private static void write(Path target, String content) {
        try {
            Files.createDirectories(Objects.requireNonNull(target.getParent()));
            Files.writeString(target, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String plural(String name) {
        if (name.endsWith("s")
                || name.endsWith("x")
                || name.endsWith("z")
                || name.endsWith("ch")
                || name.endsWith("sh")) {
            return name + "es";
        }
        if (name.endsWith("y") && name.length() > 1 && "aeiou".indexOf(name.charAt(name.length() - 2)) < 0) {
            return name.substring(0, name.length() - 1) + "ies";
        }
        return name + "s";
    }

    static String capitalize(String value) {
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
    }
}
