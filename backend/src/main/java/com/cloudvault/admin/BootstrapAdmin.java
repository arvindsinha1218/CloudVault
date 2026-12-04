package com.cloudvault.admin;

import com.cloudvault.common.AppProperties;
import com.cloudvault.domain.Tenant;
import com.cloudvault.domain.User;
import com.cloudvault.repo.UserRepository;
import com.cloudvault.tenant.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the platform administrator from ADMIN_EMAIL / ADMIN_PASSWORD on first start. */
@Slf4j
@Component
@RequiredArgsConstructor
public class BootstrapAdmin implements ApplicationRunner {
    private final AppProperties props;
    private final UserRepository users;
    private final TenantService tenants;
    private final PasswordEncoder encoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var cfg = props.bootstrapAdmin();
        if (cfg.password() == null || cfg.password().isBlank() || users.existsByEmailIgnoreCase(cfg.email())) return;
        User u = new User();
        u.setEmail(cfg.email().toLowerCase());
        u.setFullName("Platform Admin");
        u.setPlatformRole("ADMIN");
        u.setPasswordHash(encoder.encode(cfg.password()));
        users.save(u);
        Tenant t = tenants.createTenant("CloudVault Operations", "BUSINESS", u);
        u.setDefaultTenantId(t.getId());
        log.info("Created platform admin {}", u.getEmail());
    }
}
