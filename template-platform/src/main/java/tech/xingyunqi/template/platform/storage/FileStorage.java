package tech.xingyunqi.template.platform.storage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/** 按对象键存取文件：local 或 S3 兼容存储。 */
public interface FileStorage {

    void put(String key, InputStream content, long size, String contentType) throws IOException;

    /** 不存在时抛 {@link java.nio.file.NoSuchFileException}。 */
    InputStream open(String key) throws IOException;

    /** 不存在时忽略。 */
    void delete(String key) throws IOException;

    /** S3 的预签名 GET 地址；local 返回空，由服务按约定 §11.5 生成签名地址。 */
    Optional<URI> presignedGetUrl(String key, Duration ttl);
}
