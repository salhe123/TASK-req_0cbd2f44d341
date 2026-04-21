package com.viewer.common;

public final class ErrorCodes {
    public static final String VALIDATION_FAILED = "validation_failed";
    public static final String INVALID_FORMAT = "invalid_format";
    public static final String ZOOM_OUT_OF_RANGE = "zoom_out_of_range";
    public static final String INVALID_ROTATION = "invalid_rotation";
    public static final String UNAUTHENTICATED = "unauthenticated";
    public static final String SESSION_EXPIRED = "session_expired";
    public static final String FORBIDDEN = "forbidden";
    public static final String NOT_FOUND = "not_found";
    public static final String DUPLICATE_REVISION = "duplicate_revision";
    public static final String REVISION_LIMIT_EXCEEDED = "revision_limit_exceeded";
    public static final String USER_LIMIT_EXCEEDED = "user_limit_exceeded";
    public static final String ACCOUNT_LOCKED = "account_locked";
    public static final String RATE_LIMITED = "rate_limited";
    public static final String INTERNAL_ERROR = "internal_error";
    public static final String INVALID_CREDENTIALS = "invalid_credentials";

    private ErrorCodes() {}
}
