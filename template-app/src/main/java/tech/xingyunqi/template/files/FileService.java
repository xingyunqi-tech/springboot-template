package tech.xingyunqi.template.files;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tech.xingyunqi.template.files.persistence.FileEntity;
import tech.xingyunqi.template.files.persistence.FileRepository;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.storage.ContentTypes;
import tech.xingyunqi.template.platform.storage.FileStorage;
import tech.xingyunqi.template.platform.storage.SignedUrls;
import tech.xingyunqi.template.platform.storage.StorageProperties;

/** 约定 §11.5：上传、读取本人文件、签名地址下载。存储读写不在事务内。 */
@Service
public class FileService {

    static final String CONTENT_PATH = "/api/v1/files/%s/content?expires=%d&signature=%s";
    private static final Logger LOG = LoggerFactory.getLogger(FileService.class);

    private final FileRepository files;
    private final FilePurposes purposes;
    private final FileStorage storage;
    private final SignedUrls signedUrls;
    private final StorageProperties properties;

    public FileService(
            FileRepository files,
            FilePurposes purposes,
            FileStorage storage,
            SignedUrls signedUrls,
            StorageProperties properties) {
        this.files = files;
        this.purposes = purposes;
        this.storage = storage;
        this.signedUrls = signedUrls;
        this.properties = properties;
    }

    /**
     * 用途未知 422（{@code purpose}，{@code enum}）；超过上限 413 {@code file.tooLarge}；类型不在白名单 422 {@code file.typeNotAllowed}。
     */
    public StoredFile upload(UUID ownerId, String purposeCode, String originalName, long size, InputStream input) {
        FilePurpose purpose = purposes.find(purposeCode)
                .orElseThrow(() -> ValidationException.of("purpose", "enum", Map.of("values", purposes.codes())));
        if (size > purpose.maxBytes()) {
            throw new AppException(ErrorCode.FILE_TOO_LARGE);
        }
        String storageKey = "files/" + UUID.randomUUID();
        String contentType;
        String sha256;
        try (BufferedInputStream buffered = new BufferedInputStream(input)) {
            buffered.mark(ContentTypes.HEAD_LENGTH);
            contentType = ContentTypes.detect(buffered.readNBytes(ContentTypes.HEAD_LENGTH));
            buffered.reset();
            if (!purpose.contentTypes().contains(contentType)) {
                throw new AppException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
            }
            MessageDigest digest = sha256();
            storage.put(storageKey, new DigestInputStream(buffered, digest), size, contentType);
            sha256 = HexFormat.of().formatHex(digest.digest());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try {
            return view(files.save(new FileEntity(
                    null,
                    ownerId,
                    purpose.code(),
                    fileName(originalName),
                    storageKey,
                    contentType,
                    size,
                    sha256,
                    null,
                    null)));
        } catch (RuntimeException e) {
            deleteObject(storageKey);
            throw e;
        }
    }

    /** 不存在或不属于该用户时 404 {@code common.notFound}。 */
    public StoredFile get(UUID ownerId, UUID id) {
        return files.findByIdAndOwnerId(id, ownerId)
                .map(this::view)
                .orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
    }

    /** 签名无效、过期或文件不存在时 404 {@code common.notFound}。 */
    /** 签名缺失、格式错误、无效或过期时 404。 */
    public FileContent content(UUID id, @Nullable String expires, @Nullable String signature) {
        long expiresAt;
        try {
            expiresAt = expires == null ? -1 : Long.parseLong(expires);
        } catch (NumberFormatException e) {
            expiresAt = -1;
        }
        if (signature == null || expiresAt < 0 || !signedUrls.verify(id.toString(), expiresAt, signature)) {
            throw new AppException(ErrorCode.NOT_FOUND);
        }
        FileEntity file = files.findById(id).orElseThrow(() -> new AppException(ErrorCode.NOT_FOUND));
        try {
            return new FileContent(file.name(), file.contentType(), file.size(), storage.open(file.storageKey()));
        } catch (NoSuchFileException e) {
            throw new AppException(ErrorCode.NOT_FOUND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 本人上传的 {@code purpose} 用途文件；否则 422（{@code field}，{@code exists}）。 */
    public void requireOwned(UUID ownerId, UUID id, FilePurpose purpose, String field) {
        boolean owned = files.findByIdAndOwnerId(id, ownerId)
                .filter(file -> file.purpose().equals(purpose.code()))
                .isPresent();
        if (!owned) {
            throw ValidationException.of(field, "exists");
        }
    }

    public Optional<String> url(UUID id) {
        return files.findById(id).map(this::url);
    }

    /** 删除该用户的全部文件；可重复调用。 */
    public void deleteOwnedBy(UUID ownerId) {
        List<FileEntity> owned = files.findByOwnerId(ownerId);
        for (FileEntity file : owned) {
            try {
                storage.delete(file.storageKey());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            files.deleteById(Objects.requireNonNull(file.id()));
        }
    }

    private StoredFile view(FileEntity file) {
        return new StoredFile(
                Objects.requireNonNull(file.id()),
                file.name(),
                file.size(),
                file.contentType(),
                file.purpose(),
                url(file),
                Objects.requireNonNull(file.createdAt()));
    }

    private String url(FileEntity file) {
        return storage.presignedGetUrl(file.storageKey(), properties.urlTtl())
                .map(Object::toString)
                .orElseGet(() -> {
                    String id = Objects.requireNonNull(file.id()).toString();
                    SignedUrls.Signature signature = signedUrls.sign(id, properties.urlTtl());
                    return CONTENT_PATH.formatted(id, signature.expires(), signature.signature());
                });
    }

    private void deleteObject(String storageKey) {
        try {
            storage.delete(storageKey);
        } catch (IOException | RuntimeException e) {
            LOG.error("Deleting orphaned object {} failed", storageKey, e);
        }
    }

    static String fileName(String original) {
        String name = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", "")
                .strip();
        if (name.isEmpty()) {
            return "file";
        }
        return name.codePointCount(0, name.length()) <= 255 ? name : name.substring(0, name.offsetByCodePoints(0, 255));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
