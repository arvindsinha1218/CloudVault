package com.cloudvault.common;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Lets the app use a standard Postgres URL (as given by Neon, Render, Heroku…):
 * {@code postgresql://user:password@host[:port]/db?sslmode=require}.
 * Prefers DATABASE_URL_UNPOOLED (direct connection, needed by Flyway) over DATABASE_URL.
 * An explicit DB_URL (JDBC form) still wins, so local Docker setups are unaffected.
 */
public class DatabaseUrlEnvironment implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        if (hasText(env.getProperty("DB_URL"))) return;
        String raw = env.getProperty("DATABASE_URL_UNPOOLED");
        if (!hasText(raw)) raw = env.getProperty("DATABASE_URL");
        if (!hasText(raw)) return;
        // Tolerate values copied with surrounding quotes (e.g. from a .env file).
        String url = raw.trim().replaceAll("^[\"']|[\"']$", "");
        env.getPropertySources().addFirst(new MapPropertySource("databaseUrl", toDataSourceProperties(url)));
    }

    static Map<String, Object> toDataSourceProperties(String raw) {
        URI uri = URI.create(raw);
        if (!"postgres".equals(uri.getScheme()) && !"postgresql".equals(uri.getScheme())) {
            throw new IllegalArgumentException("DATABASE_URL must start with postgres:// or postgresql://");
        }
        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
        if (uri.getPort() > 0) jdbc.append(':').append(uri.getPort());
        jdbc.append(uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/postgres" : uri.getRawPath());
        String query = uri.getRawQuery();
        // channel_binding is a libpq option the JDBC driver doesn't understand; TLS is still required via sslmode.
        if (query != null) {
            query = String.join("&", java.util.Arrays.stream(query.split("&"))
                    .filter(p -> !p.startsWith("channel_binding=")).toList());
        }
        jdbc.append('?').append(query == null || query.isEmpty() ? "sslmode=require" : query);

        Map<String, Object> props = new HashMap<>();
        props.put("spring.datasource.url", jdbc.toString());
        String userInfo = uri.getRawUserInfo();
        if (userInfo != null) {
            int i = userInfo.indexOf(':');
            props.put("spring.datasource.username", decode(i < 0 ? userInfo : userInfo.substring(0, i)));
            if (i >= 0) props.put("spring.datasource.password", decode(userInfo.substring(i + 1)));
        }
        return props;
    }

    private static String decode(String s) {
        return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8); // keep literal "+"
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
