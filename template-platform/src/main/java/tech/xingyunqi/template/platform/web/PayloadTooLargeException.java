package tech.xingyunqi.template.platform.web;

/** 请求体超过 {@code BODY_LIMIT}。 */
public final class PayloadTooLargeException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PayloadTooLargeException(long limit) {
        super("Request body exceeds " + limit + " bytes");
    }
}
