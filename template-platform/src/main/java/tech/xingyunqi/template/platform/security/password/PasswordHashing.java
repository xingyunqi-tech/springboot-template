package tech.xingyunqi.template.platform.security.password;

import java.util.concurrent.Semaphore;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

/** 约定 §5.4：argon2id（m=19456 KiB、t=2、p=1）PHC 字符串；并发数受 {@code PASSWORD_HASH_CONCURRENCY} 限制；账号不存在时对固定假哈希执行一次校验。 */
public final class PasswordHashing {

    public static final int MEMORY_KIB = 19_456;
    public static final int ITERATIONS = 2;
    public static final int PARALLELISM = 1;
    static final int SALT_LENGTH = 16;
    static final int HASH_LENGTH = 32;
    private static final int HASH_BASE64_LENGTH = (HASH_LENGTH * 8 + 5) / 6;

    private final Argon2PasswordEncoder encoder;
    private final Semaphore permits;
    private final String dummyHash;

    public PasswordHashing(int concurrency) {
        this(new Argon2PasswordEncoder(SALT_LENGTH, HASH_LENGTH, PARALLELISM, MEMORY_KIB, ITERATIONS), concurrency);
    }

    PasswordHashing(Argon2PasswordEncoder encoder, int concurrency) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("PASSWORD_HASH_CONCURRENCY must be at least 1");
        }
        this.encoder = encoder;
        this.permits = new Semaphore(concurrency, true);
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public String hash(String password) {
        return withPermit(() -> encoder.encode(password));
    }

    /** {@code hash} 为 null（账号不存在或未设置密码）时对假哈希校验后返回 false。 */
    public boolean matches(String password, @Nullable String hash) {
        if (hash == null) {
            withPermit(() -> encoder.matches(password, dummyHash));
            return false;
        }
        return withPermit(() -> encoder.matches(password, hash));
    }

    /** 不是 argon2id，或 {@code m}、{@code t}、{@code p}、哈希长度与当前参数不同。 */
    public boolean needsRehash(String hash) {
        String[] parts = hash.split("\\$", -1);
        if (parts.length != 6 || !parts[0].isEmpty() || !"argon2id".equals(parts[1])) {
            return true;
        }
        String expected = "m=" + MEMORY_KIB + ",t=" + ITERATIONS + ",p=" + PARALLELISM;
        return !"v=19".equals(parts[2]) || !expected.equals(parts[3]) || parts[5].length() != HASH_BASE64_LENGTH;
    }

    private <T> T withPermit(java.util.function.Supplier<T> work) {
        try {
            permits.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for a password hashing permit", e);
        }
        try {
            return work.get();
        } finally {
            permits.release();
        }
    }
}
