package com.cloudvault.tenant;

import com.cloudvault.auth.AuthService;
import com.cloudvault.domain.Tenant;
import com.cloudvault.domain.User;
import com.cloudvault.repo.UserRepository;
import com.cloudvault.security.AuthUser;
import com.cloudvault.security.CurrentUser;
import com.cloudvault.tenant.TenantDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TenantController {
    private final TenantService service;
    private final AuthService authService;
    private final UserRepository users;

    @GetMapping("/tenants")
    public List<TenantDto> mine() {
        return service.myTenants(CurrentUser.get().userId());
    }

    /** Creates an additional (business) workspace owned by the caller and switches into it. */
    @PostMapping("/tenants")
    public Map<String, Object> create(@Valid @RequestBody CreateTenantRequest req) {
        AuthUser u = CurrentUser.get();
        User user = users.findById(u.userId()).orElseThrow();
        Tenant t = service.createTenant(req.name(), "BUSINESS", user);
        return authService.switchTenant(u, t.getId());
    }

    @GetMapping("/tenants/current")
    public TenantDto current() {
        return service.current(CurrentUser.get());
    }

    @PatchMapping("/tenants/current")
    public TenantDto rename(@Valid @RequestBody RenameTenantRequest req) {
        return service.rename(CurrentUser.requireTenantAdmin(), req.name());
    }

    @GetMapping("/tenants/current/members")
    public List<MemberDto> members() {
        return service.members(CurrentUser.get());
    }

    @PostMapping("/tenants/{id}/members")
    public InvitationDto invite(@PathVariable UUID id, @Valid @RequestBody InviteRequest req) {
        return service.invite(CurrentUser.get(), id, req);
    }

    @PatchMapping("/tenants/current/members/{userId}")
    public void changeRole(@PathVariable UUID userId, @Valid @RequestBody RoleRequest req) {
        service.changeRole(CurrentUser.get(), userId, req.role());
    }

    @DeleteMapping("/tenants/current/members/{userId}")
    public void remove(@PathVariable UUID userId) {
        service.removeMember(CurrentUser.get(), userId);
    }

    @GetMapping("/tenants/current/invitations")
    public List<InvitationDto> sentInvitations() {
        return service.pendingForTenant(CurrentUser.get());
    }

    @DeleteMapping("/tenants/current/invitations/{id}")
    public void revokeInvitation(@PathVariable UUID id) {
        service.revokeInvitation(CurrentUser.get(), id);
    }

    @GetMapping("/invitations")
    public List<InvitationDto> myInvitations() {
        return service.myInvitations(CurrentUser.get());
    }

    @PostMapping("/invitations/{id}/accept")
    public TenantDto accept(@PathVariable UUID id) {
        return service.respond(CurrentUser.get(), id, true);
    }

    @PostMapping("/invitations/{id}/decline")
    public void decline(@PathVariable UUID id) {
        service.respond(CurrentUser.get(), id, false);
    }
}
