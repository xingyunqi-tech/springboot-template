package tech.xingyunqi.template.files;

import java.io.InputStream;

/** {@code getFileContent} 的响应内容；调用方负责关闭 {@code content}。 */
public record FileContent(String name, String contentType, long size, InputStream content) {}
