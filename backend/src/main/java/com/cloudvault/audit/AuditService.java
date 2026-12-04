package com.cloudvault.audit;

import com.cloudvault.domain.AuditLog;
import com.cloudvault.repo.AuditRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {
    private final AuditRepository repo;

    public void record(UUID tenantId, UUID actorId, String action, String resourceType, UUID resourceId, String detail) {
        AuditLog log = new AuditLog();
        log.setTenantId(tenantId);
        log.setActorId(actorId);
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setDetail(detail == null ? null : detail.length() > 1000 ? detail.substring(0, 1000) : detail);
        log.setIpAddress(clientIp());
        repo.save(log);
    }

    private String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            return req.getRemoteAddr();
        }
        return null;
    }
}
