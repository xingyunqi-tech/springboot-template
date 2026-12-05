package tech.xingyunqi.template.integrations.alipay;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AlipayClientTest {

    @Test
    void extractsRawSignedContentIncludingNestedBracesInStrings() {
        String content = "{\"user_id\":\"2088\",\"note\":\"a}b\\\"{\",\"nested\":{\"x\":1}}";
        String raw = "{\"alipay_system_oauth_token_response\":" + content + ",\"sign\":\"abc\"}";
        assertThat(AlipayClient.signedContent(raw, AlipayClient.RESPONSE)).isEqualTo(content);
        assertThat(AlipayClient.signedContent(raw, AlipayClient.ERROR_RESPONSE)).isNull();
    }

    @Test
    void signsSortedNonEmptyParameters() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("method", "m");
        params.put("app_id", "1");
        params.put("empty", "");
        assertThat(AlipayClient.signString(params)).isEqualTo("app_id=1&method=m");
    }
}
