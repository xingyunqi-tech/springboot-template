package tech.xingyunqi.template.platform.error;

/** 约定 §2.4 错误码表。 */
public enum ErrorCode {
    BAD_REQUEST("common.badRequest", 400, 40000),
    MALFORMED_JSON("common.malformedJson", 400, 40001),
    UNAUTHORIZED("common.unauthorized", 401, 40100),
    AUTH_TOKEN_EXPIRED("auth.tokenExpired", 401, 40101),
    AUTH_INVALID_CREDENTIALS("auth.invalidCredentials", 401, 40102),
    AUTH_REFRESH_TOKEN_REUSED("auth.refreshTokenReused", 401, 40103),
    AUTH_REFRESH_TOKEN_INVALID("auth.refreshTokenInvalid", 401, 40104),
    FORBIDDEN("common.forbidden", 403, 40300),
    AUTH_ACCOUNT_DISABLED("auth.accountDisabled", 403, 40301),
    AUTH_EMAIL_NOT_VERIFIED("auth.emailNotVerified", 403, 40302),
    AUTH_REAUTH_REQUIRED("auth.reauthRequired", 403, 40303),
    NOT_FOUND("common.notFound", 404, 40400),
    AUTH_PROVIDER_DISABLED("auth.providerDisabled", 404, 40401),
    AUTH_SESSION_NOT_FOUND("auth.sessionNotFound", 404, 40402),
    USER_NOT_FOUND("user.notFound", 404, 40403),
    METHOD_NOT_ALLOWED("common.methodNotAllowed", 405, 40500),
    CONFLICT("common.conflict", 409, 40900),
    USER_EMAIL_TAKEN("user.emailTaken", 409, 40901),
    USER_PHONE_TAKEN("user.phoneTaken", 409, 40902),
    IDEMPOTENCY_IN_PROGRESS("common.idempotencyInProgress", 409, 40903),
    ROLE_LAST_ADMIN("role.lastAdmin", 409, 40904),
    PAYLOAD_TOO_LARGE("common.payloadTooLarge", 413, 41300),
    FILE_TOO_LARGE("file.tooLarge", 413, 41301),
    UNSUPPORTED_MEDIA_TYPE("common.unsupportedMediaType", 415, 41500),
    VALIDATION_FAILED("common.validationFailed", 422, 42200),
    AUTH_VERIFICATION_CODE_INVALID("auth.verificationCodeInvalid", 422, 42201),
    AUTH_VERIFICATION_TOKEN_INVALID("auth.verificationTokenInvalid", 422, 42202),
    AUTH_PASSWORD_INCORRECT("auth.passwordIncorrect", 422, 42203),
    FILE_TYPE_NOT_ALLOWED("file.typeNotAllowed", 422, 42204),
    IDEMPOTENCY_KEY_MISMATCH("common.idempotencyKeyMismatch", 422, 42205),
    AUTH_PROVIDER_CODE_INVALID("auth.providerCodeInvalid", 422, 42206),
    TOO_MANY_REQUESTS("common.tooManyRequests", 429, 42900),
    AUTH_SEND_TOO_FREQUENT("auth.sendTooFrequent", 429, 42901),
    AUTH_VERIFICATION_LOCKED("auth.verificationLocked", 429, 42902),
    INTERNAL_ERROR("common.internalError", 500, 50000),
    BAD_GATEWAY("common.badGateway", 502, 50200),
    SERVICE_UNAVAILABLE("common.serviceUnavailable", 503, 50300);

    private final String key;
    private final int status;
    private final int code;

    ErrorCode(String key, int status, int code) {
        this.key = key;
        this.status = status;
        this.code = code;
    }

    public String key() {
        return key;
    }

    public int status() {
        return status;
    }

    public int code() {
        return code;
    }
}
