package tech.xingyunqi.template.platform.mail;

/** 渲染后的主题与 HTML 正文。 */
public record RenderedMail(String subject, String html) {}
