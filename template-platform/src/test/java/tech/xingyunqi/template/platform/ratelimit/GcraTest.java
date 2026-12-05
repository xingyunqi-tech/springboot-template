package tech.xingyunqi.template.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GcraTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long INTERVAL = 1_000;
    private static final int BURST = 3;

    @Test
    void allowsBurstConsecutiveRequestsThenRejects() {
        Long tat = null;
        for (int remaining = BURST - 1; remaining >= 0; remaining--) {
            Gcra.Outcome outcome = Gcra.consume(tat, NOW, INTERVAL, BURST);
            assertThat(outcome.decision().allowed()).isTrue();
            assertThat(outcome.decision().remaining()).isEqualTo(remaining);
            assertThat(outcome.decision().limit()).isEqualTo(BURST);
            tat = outcome.tat();
        }
        assertThat(tat).isEqualTo(NOW + BURST * INTERVAL);
        Gcra.Outcome rejected = Gcra.consume(tat, NOW, INTERVAL, BURST);
        assertThat(rejected.decision().allowed()).isFalse();
        assertThat(rejected.tat()).isNull();
        assertThat(rejected.decision().retryAfterMillis()).isEqualTo(INTERVAL);
        assertThat(rejected.decision().resetMillis()).isEqualTo(BURST * INTERVAL);
    }

    @Test
    void reportsResetAsTimeUntilFullBurst() {
        Gcra.Outcome first = Gcra.consume(null, NOW, INTERVAL, BURST);
        assertThat(first.decision().resetMillis()).isEqualTo(INTERVAL);
        assertThat(first.decision().resetSeconds()).isEqualTo(1);
    }

    @Test
    void recoversOneRequestPerInterval() {
        Long tat = NOW + BURST * INTERVAL;
        Gcra.Outcome later = Gcra.consume(tat, NOW + INTERVAL, INTERVAL, BURST);
        assertThat(later.decision().allowed()).isTrue();
        assertThat(later.decision().remaining()).isZero();
    }

    @Test
    void ignoresStaleTatInThePast() {
        Gcra.Outcome outcome = Gcra.consume(NOW - 60_000, NOW, INTERVAL, BURST);
        assertThat(outcome.decision().remaining()).isEqualTo(BURST - 1);
        assertThat(outcome.tat()).isEqualTo(NOW + INTERVAL);
    }

    @Test
    void peekDoesNotCountAndReportsCurrentRemaining() {
        assertThat(Gcra.peek(null, NOW, INTERVAL, BURST).remaining()).isEqualTo(BURST);
        long full = NOW + BURST * INTERVAL;
        assertThat(Gcra.peek(full, NOW, INTERVAL, BURST).allowed()).isFalse();
        assertThat(Gcra.peek(full - INTERVAL, NOW, INTERVAL, BURST).remaining()).isEqualTo(1);
    }

    @Test
    void roundsRetryAfterUpToAtLeastOneSecond() {
        assertThat(new Decision(false, 1, 0, 0, 1).retryAfterSeconds()).isEqualTo(1);
        assertThat(new Decision(false, 1, 0, 0, 1_001).retryAfterSeconds()).isEqualTo(2);
        assertThat(new Decision(true, 1, 1, 0, 0).resetSeconds()).isZero();
    }
}
