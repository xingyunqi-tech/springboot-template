package tech.xingyunqi.template.integrations.sms;

/** 发送验证码短信；失败时抛 502 {@code common.badGateway}。 */
public interface SmsSender {

    void sendCode(String phone, String code);
}
