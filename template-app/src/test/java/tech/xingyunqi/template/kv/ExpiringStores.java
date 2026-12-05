package tech.xingyunqi.template.kv;

import java.time.Clock;

/** 测试用的进程内 {@link ExpiringStore}。 */
public final class ExpiringStores {

    private ExpiringStores() {}

    public static ExpiringStore memory(Clock clock) {
        return new MemoryExpiringStore(clock);
    }
}
