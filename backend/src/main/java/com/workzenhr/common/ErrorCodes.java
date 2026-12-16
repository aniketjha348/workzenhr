package com.workzenhr.common;

/**
 * Stable, generic error codes carried in {@link ApiResponse#errorCode()}
 * (master prompt §10: consistent error envelopes with stable codes).
 *
 * <p>Deliberately small: only clearly generic cases that modules already
 * throw around. Module-specific codes stay with their module. Renaming a
 * value here is a breaking wire change — clients may switch on these.
 */
public final class ErrorCodes {

    /** Referenced resource does not exist (typically HTTP 404). */
    public static final String NOT_FOUND = "NOT_FOUND";

    /** Request/input failed validation (typically HTTP 400). */
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";

    /** Caller is not authenticated (typically HTTP 401). */
    public static final String UNAUTHORIZED = "UNAUTHORIZED";

    /** Caller is authenticated but not allowed (typically HTTP 403). */
    public static final String FORBIDDEN = "FORBIDDEN";

    /** Request conflicts with current state (typically HTTP 409). */
    public static final String CONFLICT = "CONFLICT";

    /** Wrong HTTP verb for an existing path (HTTP 405). */
    public static final String METHOD_NOT_ALLOWED = "METHOD_NOT_ALLOWED";

    /** Request body media type the endpoint does not accept (HTTP 415). */
    public static final String UNSUPPORTED_MEDIA_TYPE = "UNSUPPORTED_MEDIA_TYPE";

    /** Uploaded file/request exceeds the configured multipart size limit (HTTP 413). */
    public static final String PAYLOAD_TOO_LARGE = "PAYLOAD_TOO_LARGE";

    /** Unexpected server failure (HTTP 500); message never leaks internals. */
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private ErrorCodes() {
        throw new AssertionError("ErrorCodes is a constants class and must not be instantiated");
    }
}
