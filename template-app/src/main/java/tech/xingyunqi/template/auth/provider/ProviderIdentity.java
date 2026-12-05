package tech.xingyunqi.template.auth.provider;

import org.jspecify.annotations.Nullable;

/** 第三方返回的身份：{@code subject} 为 openid 或支付宝 user_id。 */
public record ProviderIdentity(String subject, @Nullable String unionId) {}
