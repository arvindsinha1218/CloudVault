package com.cloudvault.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "cloudvault")
public record AppProperties(
        String publicWebUrl,
        String publicApiUrl,
        List<String> corsOrigins,
        String environment,
        Jwt jwt,
        Storage storage,
        Billing billing,
        BootstrapAdmin bootstrapAdmin,
        Worker worker,
        RateLimit rateLimit) {

    public record Jwt(String secret, int accessTtlMinutes, int refreshTtlDays) {}

    public record Storage(String provider, int urlTtlSeconds, int uploadSessionTtlMinutes,
                          int maxConcurrentUploadsPerUser, Local local, Oci oci) {
        public record Local(String root, String signingSecret) {}
        public record Oci(String region, String namespace, String bucket, String auth, String configFile, String profile,
                          String tenancyId, String userId, String fingerprint, String privateKey) {}
    }

    public record Billing(String gateway, int graceDays, String mockWebhookSecret, Razorpay razorpay) {
        public record Razorpay(String keyId, String keySecret, String webhookSecret) {}
    }

    public record BootstrapAdmin(String email, String password) {}

    public record Worker(boolean enabled, long scanIntervalMs, long cleanupIntervalMs, String reconcileCron) {}

    public record RateLimit(int loginPerMinute, int uploadPerMinute, int downloadPerMinute, int publicSharePerMinute) {}

    public boolean isDev() {
        return "dev".equalsIgnoreCase(environment);
    }
}
