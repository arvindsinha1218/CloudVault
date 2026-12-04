package com.cloudvault.storage;

import com.cloudvault.common.AppProperties;
import com.oracle.bmc.Region;
import com.oracle.bmc.auth.AbstractAuthenticationDetailsProvider;
import com.oracle.bmc.auth.ConfigFileAuthenticationDetailsProvider;
import com.oracle.bmc.auth.InstancePrincipalsAuthenticationDetailsProvider;
import com.oracle.bmc.auth.SimpleAuthenticationDetailsProvider;
import com.oracle.bmc.auth.StringPrivateKeySupplier;
import com.oracle.bmc.model.BmcException;
import com.oracle.bmc.model.Range;
import com.oracle.bmc.objectstorage.ObjectStorageClient;
import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails;
import com.oracle.bmc.objectstorage.requests.*;
import com.oracle.bmc.objectstorage.responses.HeadObjectResponse;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * OCI Object Storage provider. Uses object-scoped Pre-Authenticated Requests (PARs) with short expiry for
 * direct browser upload/download. Bucket stays private. Auth prefers instance principals (no API keys in config).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "cloudvault.storage.provider", havingValue = "oci")
public class OciStorageProvider implements StorageProvider {
    private final ObjectStorageClient client;
    private final String namespace;
    private final String bucket;
    private final String endpoint;
    private final AppProperties props;

    public OciStorageProvider(AppProperties props) throws IOException {
        this.props = props;
        var cfg = props.storage().oci();
        AbstractAuthenticationDetailsProvider auth = switch (cfg.auth()) {
            case "config_file" -> new ConfigFileAuthenticationDetailsProvider(
                    cfg.configFile().replace("~", System.getProperty("user.home")), cfg.profile());
            // For hosts outside OCI: key material comes from environment variables / the host's secret store.
            case "api_key" -> SimpleAuthenticationDetailsProvider.builder()
                    .tenantId(cfg.tenancyId())
                    .userId(cfg.userId())
                    .fingerprint(cfg.fingerprint())
                    // Accept the PEM either with real newlines or with literal "\n" sequences (single-line env vars).
                    .privateKeySupplier(new StringPrivateKeySupplier(cfg.privateKey().replace("\\n", "\n")))
                    .region(Region.fromRegionId(cfg.region()))
                    .build();
            default -> InstancePrincipalsAuthenticationDetailsProvider.builder().build();
        };
        this.client = ObjectStorageClient.builder().region(Region.fromRegionId(cfg.region())).build(auth);
        this.bucket = cfg.bucket();
        this.namespace = cfg.namespace() == null || cfg.namespace().isBlank()
                ? client.getNamespace(GetNamespaceRequest.builder().build()).getValue()
                : cfg.namespace();
        this.endpoint = "https://objectstorage." + cfg.region() + ".oraclecloud.com";
        log.info("OCI Object Storage: namespace={} bucket={} region={}", namespace, bucket, cfg.region());
    }

    @Override
    public PresignedUrl createUploadUrl(String objectKey, String contentType, long maxBytes) {
        Instant exp = Instant.now().plusSeconds(props.storage().urlTtlSeconds());
        String uri = createPar(objectKey, CreatePreauthenticatedRequestDetails.AccessType.ObjectWrite, exp);
        return new PresignedUrl(endpoint + uri, "PUT", Map.of("Content-Type", contentType), exp);
    }

    @Override
    public PresignedUrl createDownloadUrl(String objectKey, String fileName, String contentType, String disposition) {
        Instant exp = Instant.now().plusSeconds(props.storage().urlTtlSeconds());
        String uri = createPar(objectKey, CreatePreauthenticatedRequestDetails.AccessType.ObjectRead, exp);
        return new PresignedUrl(endpoint + uri, "GET", Map.of(), exp);
    }

    private String createPar(String objectKey, CreatePreauthenticatedRequestDetails.AccessType type, Instant exp) {
        var details = CreatePreauthenticatedRequestDetails.builder()
                .name("cv-" + UUID.randomUUID())
                .objectName(objectKey)
                .accessType(type)
                .timeExpires(Date.from(exp))
                .build();
        var res = client.createPreauthenticatedRequest(CreatePreauthenticatedRequestRequest.builder()
                .namespaceName(namespace).bucketName(bucket).createPreauthenticatedRequestDetails(details).build());
        return res.getPreauthenticatedRequest().getAccessUri();
    }

    @Override
    public Optional<ObjectInfo> head(String objectKey) {
        try {
            HeadObjectResponse r = client.headObject(HeadObjectRequest.builder()
                    .namespaceName(namespace).bucketName(bucket).objectName(objectKey).build());
            return Optional.of(new ObjectInfo(r.getContentLength(), null));
        } catch (BmcException e) {
            if (e.getStatusCode() == 404) return Optional.empty();
            throw e;
        }
    }

    @Override
    public byte[] readPrefix(String objectKey, int maxBytes) {
        try (InputStream in = client.getObject(GetObjectRequest.builder().namespaceName(namespace).bucketName(bucket)
                .objectName(objectKey).range(new Range(0L, (long) maxBytes - 1)).build()).getInputStream()) {
            return in.readNBytes(maxBytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public InputStream open(String objectKey) {
        return client.getObject(GetObjectRequest.builder().namespaceName(namespace).bucketName(bucket)
                .objectName(objectKey).build()).getInputStream();
    }

    @Override
    public void delete(String objectKey) {
        try {
            client.deleteObject(DeleteObjectRequest.builder().namespaceName(namespace).bucketName(bucket)
                    .objectName(objectKey).build());
        } catch (BmcException e) {
            if (e.getStatusCode() != 404) throw e;
        }
    }

    @Override
    public String name() {
        return "oci";
    }

    @PreDestroy
    void close() {
        client.close();
    }
}
