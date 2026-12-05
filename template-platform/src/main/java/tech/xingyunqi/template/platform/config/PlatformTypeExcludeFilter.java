package tech.xingyunqi.template.platform.config;

import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;

/** 平台类只由自动配置注册，不参与应用对根包的组件扫描。 */
public final class PlatformTypeExcludeFilter extends TypeExcludeFilter {

    static final String PACKAGE = "tech.xingyunqi.template.platform.";
    static final Set<String> PLATFORM_PACKAGES = Set.of(
            "config",
            "error",
            "identity",
            "idempotency",
            "json",
            "mail",
            "observability",
            "ratelimit",
            "redis",
            "security",
            "storage",
            "web");

    @Override
    public boolean match(MetadataReader reader, MetadataReaderFactory factory) {
        return isPlatformClass(reader.getClassMetadata().getClassName());
    }

    static boolean isPlatformClass(String className) {
        if (!className.startsWith(PACKAGE)) {
            return false;
        }
        String rest = className.substring(PACKAGE.length());
        int dot = rest.indexOf('.');
        return dot > 0 && PLATFORM_PACKAGES.contains(rest.substring(0, dot));
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PlatformTypeExcludeFilter;
    }

    @Override
    public int hashCode() {
        return PlatformTypeExcludeFilter.class.hashCode();
    }
}
