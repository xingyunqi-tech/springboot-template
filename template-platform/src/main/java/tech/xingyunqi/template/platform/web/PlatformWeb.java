package tech.xingyunqi.template.platform.web;

/** 业务 controller 所在的根包与 API 前缀（约定 §1）。 */
public final class PlatformWeb {

    public static final String BASE_PACKAGE = "tech.xingyunqi.template";
    public static final String API_PREFIX = "/api/v1";

    private PlatformWeb() {}

    public static boolean inBasePackage(Class<?> type) {
        return type.getName().startsWith(BASE_PACKAGE + ".");
    }
}
