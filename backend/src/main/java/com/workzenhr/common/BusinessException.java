package com.workzenhr.common;

/**
 * Shared kernel — business rule todne par services ye throw karenge.
 *
 * <p>The legacy message-only constructor is unchanged in behaviour and
 * now documented as: {@link #errorCode()} {@code null}, {@link #status()}
 * {@code 400}. New code should prefer
 * {@link #BusinessException(String, int, String)} with a stable code from
 * {@link ErrorCodes} so {@code GlobalExceptionHandler} can emit the
 * matching HTTP status and envelope {@code errorCode}.
 */
public class BusinessException extends RuntimeException {

    private final String errorCode;
    private final int status;

    /** Legacy constructor: errorCode {@code null}, status {@code 400}. */
    public BusinessException(String message) {
        this(null, 400, message);
    }

    /**
     * @param errorCode stable machine code (see {@link ErrorCodes}); may be {@code null}
     * @param status    HTTP status the global handler should respond with
     * @param message   human-readable message, carried via {@code super}
     */
    public BusinessException(String errorCode, int status, String message) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    /** Stable machine code, or {@code null} for legacy message-only instances. */
    public String errorCode() {
        return errorCode;
    }

    /** HTTP status for the error envelope; {@code 400} for legacy instances. */
    public int status() {
        return status;
    }
}
