package com.cloudvault.storage;

import com.cloudvault.common.AppProperties;
import com.cloudvault.common.Crypto;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Development stand-in for OCI Object Storage. Emulates pre-authenticated requests with HMAC-signed,
 * expiring URLs served by {@link BlobController}. Keeps the same direct-upload contract as production.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "cloudvault.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalStorageProvider implements StorageProvider {
    private final Path root;
    private final String secret;
    private final AppProperties props;
    private final ObjectMapper mapper = new ObjectMapper();

    public LocalStorageProvider(AppProperties props) throws IOException {
        this.props = props;
        this.root = Path.of(props.storage().local().root()).toAbsolutePath().normalize();
        this.secret = props.storage().local().signingSecret();
        Files.createDirectories(root);
        log.info("Local object storage at {}", root);
    }

    public record Grant(String key, String op, long exp, Long max, String ct, String fn, String disp) {}

    @Override
    public PresignedUrl createUploadUrl(String objectKey, String contentType, long maxBytes) {
        Instant exp = Instant.now().plusSeconds(props.storage().urlTtlSeconds());
        String token = sign(new Grant(objectKey, "PUT", exp.getEpochSecond(), maxBytes, contentType, null, null));
        return new PresignedUrl(props.publicApiUrl() + "/api/v1/blob/" + token, "PUT",
                Map.of("Content-Type", contentType), exp);
    }

    @Override
    public PresignedUrl createDownloadUrl(String objectKey, String fileName, String contentType, String disposition) {
        Instant exp = Instant.now().plusSeconds(props.storage().urlTtlSeconds());
        String token = sign(new Grant(objectKey, "GET", exp.getEpochSecond(), null, contentType, fileName, disposition));
        return new PresignedUrl(props.publicApiUrl() + "/api/v1/blob/" + token, "GET", Map.of(), exp);
    }

    @Override
    public Optional<ObjectInfo> head(String objectKey) {
        Path p = resolve(objectKey);
        if (!Files.exists(p)) return Optional.empty();
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            long size = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                size += n;
            }
            return Optional.of(new ObjectInfo(size, HexFormat.of().formatHex(md.digest())));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read object", e);
        }
    }

    @Override
    public byte[] readPrefix(String objectKey, int maxBytes) {
        try (InputStream in = open(objectKey)) {
            return in.readNBytes(maxBytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public InputStream open(String objectKey) {
        try {
            return Files.newInputStream(resolve(objectKey));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            Files.deleteIfExists(resolve(objectKey));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String name() {
        return "local";
    }

    /** Writes an upload body, enforcing the granted size ceiling. Returns bytes written. */
    public long write(String objectKey, InputStream body, long maxBytes) throws IOException {
        Path target = resolve(objectKey);
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        long total = 0;
        try (InputStream in = body; var out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) throw new IOException("Upload exceeds the reserved size");
                out.write(buf, 0, n);
            }
        } catch (IOException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return total;
    }

    public Optional<Grant> verify(String token) {
        int dot = token.lastIndexOf('.');
        if (dot < 0) return Optional.empty();
        String payload = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        if (!Crypto.constantTimeEquals(Crypto.hmacSha256Hex(secret, payload), sig)) return Optional.empty();
        try {
            Grant g = mapper.readValue(Base64.getUrlDecoder().decode(payload), Grant.class);
            if (Instant.now().getEpochSecond() > g.exp()) return Optional.empty();
            return Optional.of(g);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private String sign(Grant g) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", g.key());
            m.put("op", g.op());
            m.put("exp", g.exp());
            m.put("max", g.max());
            m.put("ct", g.ct());
            m.put("fn", g.fn());
            m.put("disp", g.disp());
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mapper.writeValueAsString(m).getBytes(StandardCharsets.UTF_8));
            return payload + "." + Crypto.hmacSha256Hex(secret, payload);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Path resolve(String objectKey) {
        Path p = root.resolve(objectKey).normalize();
        if (!p.startsWith(root)) throw new IllegalArgumentException("Invalid object key");
        return p;
    }
}
