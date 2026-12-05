package tech.xingyunqi.template.jdbc;

import java.sql.SQLException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.postgresql.util.PGobject;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.jdbc.core.convert.JdbcConverter;
import org.springframework.data.jdbc.repository.config.AbstractJdbcConfiguration;
import org.springframework.data.jdbc.repository.config.EnableJdbcAuditing;
import org.springframework.data.mapping.PersistentPropertyAccessor;
import org.springframework.data.relational.core.mapping.RelationalMappingContext;
import org.springframework.data.relational.core.mapping.RelationalPersistentEntity;
import org.springframework.data.relational.core.mapping.RelationalPersistentProperty;
import org.springframework.data.relational.core.mapping.event.BeforeConvertCallback;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.platform.Ids;

/**
 * {@code jsonb} ↔ {@link Json} 的转换；新建实体（id 为 null）保存前填入 UUIDv7；{@code @CreatedDate} / {@code @LastModifiedDate} 取自
 * {@link Clock}。
 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
class JdbcConfiguration extends AbstractJdbcConfiguration {

    @Override
    protected Collection<String> getMappingBasePackages() {
        return List.of(TemplateApplication.class.getPackageName());
    }

    /** 与 {@code timestamptz} 精度一致，截断到微秒。 */
    @Bean
    DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    @Override
    protected List<?> userConverters() {
        return List.of(new JsonToPgObject(), new PgObjectToJson());
    }

    @Bean
    BeforeConvertCallback<Object> uuidV7Ids(RelationalMappingContext context, JdbcConverter converter) {
        return entity -> {
            RelationalPersistentEntity<?> persistent = context.getPersistentEntity(entity.getClass());
            if (persistent == null || !persistent.hasIdProperty()) {
                return entity;
            }
            return assignId(persistent, converter, entity);
        };
    }

    private static <T> T assignId(RelationalPersistentEntity<?> persistent, JdbcConverter converter, T entity) {
        @SuppressWarnings("unchecked")
        RelationalPersistentEntity<T> typed = (RelationalPersistentEntity<T>) persistent;
        PersistentPropertyAccessor<T> accessor = converter.getPropertyAccessor(typed, entity);
        RelationalPersistentProperty id = typed.getRequiredIdProperty();
        if (accessor.getProperty(id) != null) {
            return entity;
        }
        accessor.setProperty(id, Ids.uuidV7());
        return accessor.getBean();
    }

    @WritingConverter
    static final class JsonToPgObject implements Converter<Json, PGobject> {
        @Override
        public PGobject convert(Json source) {
            PGobject json = new PGobject();
            json.setType("jsonb");
            try {
                json.setValue(source.value());
            } catch (SQLException e) {
                throw new IllegalArgumentException(e);
            }
            return json;
        }
    }

    @ReadingConverter
    static final class PgObjectToJson implements Converter<PGobject, Json> {
        @Override
        public Json convert(PGobject source) {
            String value = source.getValue();
            return new Json(value == null ? "null" : value);
        }
    }
}
