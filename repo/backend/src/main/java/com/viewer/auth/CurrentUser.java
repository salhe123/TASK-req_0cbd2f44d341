package com.viewer.auth;

import jakarta.servlet.http.HttpServletRequest;

public final class CurrentUser {

    public static final String REQUEST_ATTRIBUTE = "viewer.currentUser";
    public static final String TOKEN_ATTRIBUTE   = "viewer.currentSessionToken";

    private CurrentUser() {}

    public static User from(HttpServletRequest request) {
        Object attr = request.getAttribute(REQUEST_ATTRIBUTE);
        return attr instanceof User u ? u : null;
    }

    public static String token(HttpServletRequest request) {
        Object attr = request.getAttribute(TOKEN_ATTRIBUTE);
        return attr instanceof String s ? s : null;
    }
}
