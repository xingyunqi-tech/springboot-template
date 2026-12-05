package tech.xingyunqi.template.integrations.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.xingyunqi.template.platform.observability.Masking;

/** {@code SMS_MOCK_MODE}：不发送，验证码写日志。 */
final class MockSmsSender implements SmsSender {

    private static final Logger LOG = LoggerFactory.getLogger(MockSmsSender.class);

    @Override
    public void sendCode(String phone, String code) {
        LOG.info("[MOCK SMS] code {} for {}", code, Masking.mask(phone));
    }
}
