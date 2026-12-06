package tech.xingyunqi.template.files;

import java.util.Set;

/** 上传用途：类型白名单（按文件内容识别）与大小上限；业务模块可声明 bean 追加用途。 */
public record FilePurpose(String code, Set<String> contentTypes, long maxBytes) {

    public static final FilePurpose AVATAR =
            new FilePurpose("avatar", Set.of("image/jpeg", "image/png", "image/webp"), 5L << 20);

    public FilePurpose {
        contentTypes = Set.copyOf(contentTypes);
    }
}
