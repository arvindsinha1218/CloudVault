package com.cloudvault.security;

import com.cloudvault.common.AppProperties;
import com.cloudvault.common.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed-window, per-IP rate limits for login, upload initiation, download URLs and public share endpoints.
 * In-memory: adequate for a single API instance. Move to Redis/edge limits when running multiple instances.
 */
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {
    private final AppProperties props;
    private final ObjectMapper mapper;
    private final Map<String, AtomicInteger> counters = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String group = group(req);
        if (group != null) {
            int limit = switch (group) {
                case "login" -> props.rateLimit().loginPerMinute();
                case "upload" -> props.rateLimit().uploadPerMinute();
                case "download" -> props.rateLimit().downloadPerMinute();
                default -> props.rateLimit().publicSharePerMinute();
            };
            long minute = System.currentTimeMillis() / 60_000;
            String key = group + "|" + req.getRemoteAddr() + "|" + minute;
            int count = counters.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
            if (count > limit) {
                res.setStatus(429);
                res.setHeader("Retry-After", "60");
                res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.envelope(
                        "RATE_LIMITED", "Too many requests. Please wait a minute and try again.", null));
                return;
            }
        }
        chain.doFilter(req, res);
    }

    private String group(HttpServletRequest req) {
        String p = req.getRequestURI();
        if (!"POST".equals(req.getMethod()) && !p.startsWith("/api/v1/public/")) return null;
        if (p.equals("/api/v1/auth/login") || p.equals("/api/v1/auth/register")
                || p.equals("/api/v1/auth/forgot-password") || p.equals("/api/v1/auth/reset-password")) return "login";
        if (p.equals("/api/v1/uploads/initiate")) return "upload";
        if (p.endsWith("/download-url")) return "download";
        if (p.startsWith("/api/v1/public/")) return "share";
        return null;
    }

    @Scheduled(fixedDelay = 120_000)
    void evict() {
        long minute = System.currentTimeMillis() / 60_000;
        counters.keySet().removeIf(k -> Long.parseLong(k.substring(k.lastIndexOf('|') + 1)) < minute - 1);
    }
}
