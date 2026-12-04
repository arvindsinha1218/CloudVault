package com.cloudvault.storage;

import java.io.InputStream;
import java.time.Instant;
import java.util.Optional;

/**
 * Object storage abstraction. Clients upload/download directly against short-lived, narrowly scoped URLs;
 * the API never streams file content itself in production (OCI) mode.
 */
public interface StorageProvider {

    record PresignedUrl(String url, String method, java.util.Map<String, String> headers, Instant expiresAt) {}

    record ObjectInfo(long size, String sha256) {}

    PresignedUrl createUploadUrl(String objectKey, String contentType, long maxBytes);

    /** @param disposition "attachment" or "inline" */
    PresignedUrl createDownloadUrl(String objectKey, String fileName, String contentType, String disposition);

    /** Verifies the stored object. sha256 may be null when the provider can't compute it cheaply. */
    Optional<ObjectInfo> head(String objectKey);

    /** Reads up to maxBytes from the start of the object (content sniffing / scanning). */
    byte[] readPrefix(String objectKey, int maxBytes);

    InputStream open(String objectKey);

    void delete(String objectKey);

    String name();
}
