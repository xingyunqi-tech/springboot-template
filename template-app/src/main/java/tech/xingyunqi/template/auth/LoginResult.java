package tech.xingyunqi.template.auth;

import tech.xingyunqi.template.sessions.IssuedTokens;
import tech.xingyunqi.template.users.User;

/** 约定 §5.3 登录响应的内容。 */
public record LoginResult(IssuedTokens tokens, User user) {}
