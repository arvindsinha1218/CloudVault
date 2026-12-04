package com.cloudvault.security;

import com.cloudvault.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {
    private CurrentUser() {}

    public static AuthUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthUser user)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Sign in required");
        }
        return user;
    }

    public static AuthUser requireWriter() {
        AuthUser u = get();
        if (!u.canWrite()) throw ApiException.forbidden("Your role in this workspace is read-only");
        return u;
    }

    public static AuthUser requireTenantAdmin() {
        AuthUser u = get();
        if (!u.isTenantAdmin()) throw ApiException.forbidden("Workspace owner or admin role required");
        return u;
    }
}
