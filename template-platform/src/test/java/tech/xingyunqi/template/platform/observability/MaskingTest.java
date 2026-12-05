package tech.xingyunqi.template.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MaskingTest {

    @Test
    void masksEmailsAndPhoneNumbers() {
        assertThat(Masking.mask("login alice@example.com from +8613800000000"))
                .isEqualTo("login a***@example.com from +86138****0000");
        assertThat(Masking.mask("call +14155552671 or 13800000000")).isEqualTo("call +141****2671 or 138****0000");
    }

    @Test
    void leavesOtherNumbersAlone() {
        assertThat(Masking.mask("order 12345 took 250ms")).isEqualTo("order 12345 took 250ms");
        assertThat(Masking.mask("id 1380000000012345")).isEqualTo("id 1380000000012345");
    }

    @Test
    void masksSingleEmailOrReturnsPlaceholder() {
        assertThat(Masking.email("bob@example.org")).isEqualTo("b***@example.org");
        assertThat(Masking.email("not-an-email")).isEqualTo("***");
    }
}
