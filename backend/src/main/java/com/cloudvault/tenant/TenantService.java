package com.cloudvault.tenant;

import com.cloudvault.audit.AuditService;
import com.cloudvault.billing.EntitlementService;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.domain.*;
import com.cloudvault.notification.NotificationService;
import com.cloudvault.repo.*;
import com.cloudvault.security.AuthUser;
import com.cloudvault.tenant.TenantDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TenantService {
    private final TenantRepository tenants;
    private final MemberRepository members;
    private final UserRepository users;
    private final InvitationRepository invitations;
    private final StorageUsageRepository usage;
    private final EntitlementService entitlements;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AppProperties props;

    @Transactional
    public Tenant createTenant(String name, String type, User owner) {
        Tenant t = new Tenant();
        t.setName(name.strip());
        t.setTenantType(type);
        tenants.save(t);
        members.save(new TenantMember(t.getId(), owner.getId(), "OWNER"));
        usage.save(new StorageUsage(t.getId()));
        entitlements.startFreeSubscription(t.getId());
        audit.record(t.getId(), owner.getId(), "TENANT_CREATED", "TENANT", t.getId(), type);
        return t;
    }

    public List<TenantDto> myTenants(UUID userId) {
        return members.findByUserIdAndStatus(userId, "ACTIVE").stream()
                .map(m -> toDto(tenants.findById(m.getTenantId()).orElseThrow(), m.getRole()))
                .toList();
    }

    public TenantDto toDto(Tenant t, String role) {
        Plan plan = entitlements.currentPlan(t.getId());
        return new TenantDto(t.getId(), t.getName(), t.getTenantType(), role, t.getStatus(), plan.getCode(), plan.getName());
    }

    public TenantDto current(AuthUser user) {
        return toDto(tenants.findById(user.tenantId()).orElseThrow(), user.tenantRole());
    }

    @Transactional
    public TenantDto rename(AuthUser user, String name) {
        Tenant t = tenants.findById(user.tenantId()).orElseThrow();
        t.setName(name.strip());
        audit.record(t.getId(), user.userId(), "TENANT_RENAMED", "TENANT", t.getId(), name);
        return toDto(t, user.tenantRole());
    }

    public List<MemberDto> members(AuthUser user) {
        List<TenantMember> list = members.findByTenantIdAndStatus(user.tenantId(), "ACTIVE");
        Map<UUID, User> byId = users.findAllById(list.stream().map(TenantMember::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return list.stream().map(m -> {
            User u = byId.get(m.getUserId());
            return new MemberDto(u.getId(), u.getEmail(), u.getFullName(), m.getRole(), m.getStatus(), m.getJoinedAt());
        }).toList();
    }

    @Transactional
    public InvitationDto invite(AuthUser user, UUID tenantIdFromPath, InviteRequest req) {
        // Never trust a client-provided tenant ID: it must match the authenticated tenant context.
        if (!user.tenantId().equals(tenantIdFromPath)) throw ApiException.forbidden("Not your current workspace");
        if (!user.isTenantAdmin()) throw ApiException.forbidden("Only owners and admins can invite members");
        Plan plan = entitlements.currentPlan(user.tenantId());
        long seats = members.countByTenantIdAndStatus(user.tenantId(), "ACTIVE")
                + invitations.countByTenantIdAndStatus(user.tenantId(), "PENDING");
        if (seats >= plan.getMaxUsers()) {
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "MEMBER_LIMIT_REACHED",
                    "Your " + plan.getName() + " plan allows " + plan.getMaxUsers() + " member(s). Upgrade to add more.",
                    Map.of("maxUsers", plan.getMaxUsers()));
        }
        String email = req.email().strip().toLowerCase();
        users.findByEmailIgnoreCase(email).ifPresent(existing -> {
            if (members.findByTenantIdAndUserId(user.tenantId(), existing.getId())
                    .filter(m -> "ACTIVE".equals(m.getStatus())).isPresent()) {
                throw ApiException.conflict("ALREADY_MEMBER", "This person is already a member");
            }
        });
        if (invitations.existsByTenantIdAndEmailIgnoreCaseAndStatus(user.tenantId(), email, "PENDING")) {
            throw ApiException.conflict("ALREADY_INVITED", "An invitation is already pending for this email");
        }
        Invitation inv = new Invitation();
        inv.setTenantId(user.tenantId());
        inv.setEmail(email);
        inv.setRole(req.role());
        inv.setInvitedBy(user.userId());
        inv.setExpiresAt(Instant.now().plus(Duration.ofDays(14)));
        invitations.save(inv);
        Tenant t = tenants.findById(user.tenantId()).orElseThrow();
        notifications.sendToAddress(email, "You're invited to " + t.getName() + " on CloudVault",
                user.email() + " invited you to join \"" + t.getName() + "\" as " + req.role()
                        + ". Sign in or create an account with this email at " + props.publicWebUrl() + " to accept.");
        audit.record(user.tenantId(), user.userId(), "MEMBER_INVITED", "INVITATION", inv.getId(), email + " as " + req.role());
        return toDto(inv, t);
    }

    public List<InvitationDto> pendingForTenant(AuthUser user) {
        Tenant t = tenants.findById(user.tenantId()).orElseThrow();
        return invitations.findByTenantIdAndStatusOrderByCreatedAtDesc(user.tenantId(), "PENDING").stream()
                .map(i -> toDto(i, t)).toList();
    }

    public List<InvitationDto> myInvitations(AuthUser user) {
        return invitations.findByEmailIgnoreCaseAndStatus(user.email(), "PENDING").stream()
                .filter(i -> i.getExpiresAt().isAfter(Instant.now()))
                .map(i -> toDto(i, tenants.findById(i.getTenantId()).orElseThrow())).toList();
    }

    @Transactional
    public void revokeInvitation(AuthUser user, UUID invitationId) {
        if (!user.isTenantAdmin()) throw ApiException.forbidden("Only owners and admins can manage invitations");
        Invitation inv = invitations.findById(invitationId)
                .filter(i -> i.getTenantId().equals(user.tenantId())).orElseThrow(() -> ApiException.notFound("Invitation"));
        inv.setStatus("REVOKED");
        audit.record(user.tenantId(), user.userId(), "INVITATION_REVOKED", "INVITATION", inv.getId(), inv.getEmail());
    }

    @Transactional
    public TenantDto respond(AuthUser user, UUID invitationId, boolean accept) {
        Invitation inv = invitations.findById(invitationId)
                .filter(i -> i.getEmail().equalsIgnoreCase(user.email()) && "PENDING".equals(i.getStatus()))
                .orElseThrow(() -> ApiException.notFound("Invitation"));
        if (inv.getExpiresAt().isBefore(Instant.now())) {
            inv.setStatus("EXPIRED");
            throw ApiException.badRequest("INVITATION_EXPIRED", "This invitation has expired");
        }
        Tenant t = tenants.findById(inv.getTenantId()).orElseThrow();
        if (!accept) {
            inv.setStatus("DECLINED");
            return null;
        }
        inv.setStatus("ACCEPTED");
        TenantMember m = members.findByTenantIdAndUserId(inv.getTenantId(), user.userId())
                .orElse(new TenantMember(inv.getTenantId(), user.userId(), inv.getRole()));
        m.setRole(inv.getRole());
        m.setStatus("ACTIVE");
        members.save(m);
        audit.record(t.getId(), user.userId(), "MEMBER_JOINED", "USER", user.userId(), user.email());
        return toDto(t, m.getRole());
    }

    @Transactional
    public void changeRole(AuthUser user, UUID memberUserId, String role) {
        if (!user.isTenantAdmin()) throw ApiException.forbidden("Only owners and admins can change roles");
        TenantMember m = members.findByTenantIdAndUserId(user.tenantId(), memberUserId)
                .orElseThrow(() -> ApiException.notFound("Member"));
        if ("OWNER".equals(m.getRole())) throw ApiException.badRequest("OWNER_IMMUTABLE", "The owner's role cannot be changed");
        String from = m.getRole();
        m.setRole(role);
        audit.record(user.tenantId(), user.userId(), "MEMBER_ROLE_CHANGED", "USER", memberUserId, from + " -> " + role);
    }

    @Transactional
    public void removeMember(AuthUser user, UUID memberUserId) {
        boolean self = user.userId().equals(memberUserId);
        if (!self && !user.isTenantAdmin()) throw ApiException.forbidden("Only owners and admins can remove members");
        TenantMember m = members.findByTenantIdAndUserId(user.tenantId(), memberUserId)
                .orElseThrow(() -> ApiException.notFound("Member"));
        if ("OWNER".equals(m.getRole())) throw ApiException.badRequest("OWNER_IMMUTABLE", "The owner cannot be removed");
        m.setStatus("REMOVED");
        audit.record(user.tenantId(), user.userId(), self ? "MEMBER_LEFT" : "MEMBER_REMOVED", "USER", memberUserId, null);
    }

    private InvitationDto toDto(Invitation i, Tenant t) {
        String inviter = users.findById(i.getInvitedBy()).map(User::getEmail).orElse(null);
        return new InvitationDto(i.getId(), t.getId(), t.getName(), i.getEmail(), i.getRole(), inviter,
                i.getCreatedAt(), i.getExpiresAt());
    }
}
