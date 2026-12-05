package tech.xingyunqi.template.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.xingyunqi.template.platform.error.FieldViolation;
import tech.xingyunqi.template.platform.error.ValidationException;

class WebUtilitiesTest {

    @Test
    void parsesSortAgainstWhitelist() {
        SortSpec spec = SortSpec.parse("name,-createdAt", Set.of("name", "createdAt"), "-createdAt");
        assertThat(spec.orders())
                .containsExactly(new SortSpec.Order("name", false), new SortSpec.Order("createdAt", true));
        assertThat(SortSpec.parse(null, Set.of("createdAt"), "-createdAt").orders())
                .containsExactly(new SortSpec.Order("createdAt", true));
        assertThat(SortSpec.parse(" ", Set.of("createdAt"), "createdAt").orders())
                .containsExactly(new SortSpec.Order("createdAt", false));
    }

    @Test
    void rejectsUnknownDuplicateOrEmptySortFields() {
        for (String sort : List.of("password", "name,name", "name,", "-")) {
            assertThatThrownBy(() -> SortSpec.parse(sort, Set.of("name"), "name"))
                    .isInstanceOfSatisfying(
                            ValidationException.class,
                            error -> assertThat(error.violations())
                                    .extracting(FieldViolation::field)
                                    .containsExactly("query.sort"));
        }
    }

    @Test
    void roundTripsCursors() {
        UUID id = UUID.randomUUID();
        String cursor = Cursors.encode("2026-01-01T00:00:00.000Z|x", id);
        assertThat(cursor).doesNotContain("=", "+", "/");
        assertThat(Cursors.decode(cursor)).isEqualTo(new Cursors.Position("2026-01-01T00:00:00.000Z|x", id));
    }

    @Test
    void rejectsMalformedCursors() {
        String notUuid = Base64.getUrlEncoder().withoutPadding().encodeToString("abc|key".getBytes());
        for (String cursor : List.of("***", notUuid, "")) {
            assertThatThrownBy(() -> Cursors.decode(cursor))
                    .isInstanceOfSatisfying(
                            ValidationException.class,
                            error -> assertThat(error.violations())
                                    .extracting(FieldViolation::field)
                                    .containsExactly("query.cursor"));
        }
    }

    @Test
    void computesPageDefaultsAndOffset() {
        PageQuery defaults = new PageQuery(null, null);
        assertThat(defaults.pageOrDefault()).isEqualTo(1);
        assertThat(defaults.pageSizeOrDefault()).isEqualTo(20);
        assertThat(defaults.offset()).isZero();
        assertThat(new PageQuery(3, 50).offset()).isEqualTo(100);
        PageResponse<String> page = PageResponse.of(List.of("a"), 7, new PageQuery(2, 5));
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(5);
        assertThat(page.total()).isEqualTo(7);
    }

    @Test
    void parsesByteSizes() {
        assertThat(ByteSizes.parse("1MiB")).isEqualTo(1L << 20);
        assertThat(ByteSizes.parse("512kib")).isEqualTo(512L << 10);
        assertThat(ByteSizes.parse("2MB")).isEqualTo(2L << 20);
        assertThat(ByteSizes.parse("1G")).isEqualTo(1L << 30);
        assertThat(ByteSizes.parse("1024")).isEqualTo(1024);
        assertThatThrownBy(() -> ByteSizes.parse("1 TB")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolvesLanguageByQualityAndPrimaryTag() {
        AcceptLanguageLocaleResolver resolver = new AcceptLanguageLocaleResolver("zh");
        assertThat(resolver.resolve(null)).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(resolver.resolve("en-US,en;q=0.9")).isEqualTo(Locale.forLanguageTag("en"));
        assertThat(resolver.resolve("fr, en;q=0.5, zh;q=0.8")).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(resolver.resolve("zh-CN")).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(resolver.resolve("fr")).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(resolver.resolve("en;q=0")).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(resolver.resolve(";;;")).isEqualTo(Locale.forLanguageTag("zh"));
        assertThat(new AcceptLanguageLocaleResolver("en").resolve("*")).isEqualTo(Locale.forLanguageTag("en"));
        assertThatThrownBy(() -> new AcceptLanguageLocaleResolver("fr")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void keepsValidIncomingRequestIdsAndReplacesOthers() {
        assertThat(RequestIds.resolve("abc-123:x.y_z")).isEqualTo("abc-123:x.y_z");
        assertThat(RequestIds.resolve("has space")).isNotEqualTo("has space").hasSize(36);
        assertThat(RequestIds.resolve("x".repeat(129))).hasSize(36);
        assertThat(java.util.UUID.fromString(RequestIds.resolve(null)).version())
                .isEqualTo(7);
    }

    @Test
    void mapsHttpStatusesToErrorCodes() {
        assertThat(ErrorCodes.forStatus(404).key()).isEqualTo("common.notFound");
        assertThat(ErrorCodes.forStatus(418).key()).isEqualTo("common.badRequest");
        assertThat(ErrorCodes.forStatus(504).key()).isEqualTo("common.internalError");
    }
}
