package com.workzenhr.common;

/**
 * Shared kernel — API envelope.
 * Frontend ({@code client-api.client.ts}) isi shape ki ummeed karta hai:
 * {@code { success, data, error }}. Har controller isi ko return karega
 * taaki baad me kisi bhi module ko alag service banane par bhi contract
 * na badle.
 *
 * <p>Wave C adds a 4th component, {@code errorCode} (stable machine code
 * such as {@code NOT_FOUND}; see {@link ErrorCodes}). The JSON shape is
 * now {@code {success, data, error, errorCode}} — existing clients that
 * only read the first three fields ignore the extra field, so this is
 * backward compatible. Legacy construction stays source-compatible via
 * the public 3-arg constructor below (which sets {@code errorCode} to
 * {@code null}) and the unchanged {@link #ok(Object)} /
 * {@link #fail(String)} factories.
 *
 * @param success whether the call succeeded
 * @param data    payload on success; {@code null} on failure
 * @param error   human-readable error message on failure; {@code null} on success
 * @param errorCode stable machine-readable error code on failure; {@code null}
 *                  on success and for legacy {@code fail(String)} calls
 */
public record ApiResponse<T>(boolean success, T data, String error, String errorCode) {

    /**
     * Legacy 3-arg constructor kept so existing
     * {@code new ApiResponse<>(success, data, error)} calls compile
     * unchanged; {@code errorCode} defaults to {@code null}.
     */
    public ApiResponse(boolean success, T data, String error) {
        this(success, data, error, null);
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, null);
    }

    /** Legacy factory: message only, {@code errorCode} is {@code null}. */
    public static <T> ApiResponse<T> fail(String error) {
        return new ApiResponse<>(false, null, error, null);
    }

    /** Preferred factory: stable {@code errorCode} plus human-readable message. */
    public static <T> ApiResponse<T> fail(String errorCode, String message) {
        return new ApiResponse<>(false, null, message, errorCode);
    }
}
