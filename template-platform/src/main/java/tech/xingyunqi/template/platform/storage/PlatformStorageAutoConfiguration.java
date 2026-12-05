package tech.xingyunqi.template.platform.storage;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.config.PlatformProperties;

/** {@code FILE_STORAGE} 选择 local / s3；local 存储的签名地址使用 {@code FILES_URL_SECRET}，非生产未设置时每个进程随机生成。 */
@AutoConfiguration(after = PlatformAutoConfiguration.class)
@EnableConfigurationProperties(StorageProperties.class)
public final class PlatformStorageAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    FileStorage fileStorage(StorageProperties properties) {
        return properties.storage().equals("s3")
                ? new S3FileStorage(properties.s3())
                : new LocalFileStorage(Path.of(properties.localDir()));
    }

    @Bean
    @ConditionalOnMissingBean
    SignedUrls signedUrls(StorageProperties properties, PlatformProperties platform, Clock clock) {
        String secret = properties.urlSecret();
        if (!StringUtils.hasText(secret)) {
            if (platform.production() && properties.storage().equals("local")) {
                throw new IllegalStateException("APP_ENV=production with FILE_STORAGE=local requires FILES_URL_SECRET");
            }
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            secret = HexFormat.of().formatHex(random);
        }
        return new SignedUrls(secret, clock);
    }
}
