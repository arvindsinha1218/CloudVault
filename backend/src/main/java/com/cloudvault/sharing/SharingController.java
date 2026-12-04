package com.cloudvault.sharing;

import com.cloudvault.drive.DriveDtos.DownloadUrl;
import com.cloudvault.security.CurrentUser;
import com.cloudvault.sharing.SharingService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SharingController {
    private final SharingService service;

    public record PublicDownloadRequest(String password, String disposition) {}

    @PostMapping("/files/{id}/share")
    public LinkDto createLink(@PathVariable UUID id, @Valid @RequestBody CreateLinkRequest req) {
        return service.createLink(CurrentUser.get(), id, req);
    }

    @GetMapping("/shares")
    public List<LinkDto> links(@RequestParam(required = false) UUID fileId) {
        return service.listLinks(CurrentUser.get(), fileId);
    }

    @DeleteMapping("/shares/{id}")
    public void revoke(@PathVariable UUID id) {
        service.revoke(CurrentUser.get(), id);
    }

    @GetMapping("/files/{id}/permissions")
    public List<PermissionDto> permissions(@PathVariable UUID id) {
        return service.permissions(CurrentUser.get(), id);
    }

    @PostMapping("/files/{id}/permissions")
    public PermissionDto grant(@PathVariable UUID id, @Valid @RequestBody GrantRequest req) {
        return service.grant(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/files/{id}/permissions/{permissionId}")
    public void revokePermission(@PathVariable UUID id, @PathVariable UUID permissionId) {
        service.revokePermission(CurrentUser.get(), id, permissionId);
    }

    @GetMapping("/public/shares/{token}")
    public PublicFileDto publicInfo(@PathVariable String token) {
        return service.publicInfo(token);
    }

    @PostMapping("/public/shares/{token}/download")
    public DownloadUrl publicDownload(@PathVariable String token, @RequestBody(required = false) PublicDownloadRequest req) {
        return service.publicDownload(token, req == null ? null : req.password(), req == null ? null : req.disposition());
    }
}
