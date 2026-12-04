package com.cloudvault.storage;

import java.util.UUID;

/** Opaque, UUID-based object keys (blueprint §4). Customer-facing names live only in PostgreSQL. */
public final class ObjectKeys {
    private ObjectKeys() {}

    public static String original(String env, UUID tenantId, UUID fileId) {
        return env + "/tenant/" + tenantId + "/files/" + fileId + "/original";
    }

    public static String version(String env, UUID tenantId, UUID fileId, UUID versionId) {
        return env + "/tenant/" + tenantId + "/files/" + fileId + "/versions/" + versionId;
    }
}
