package com.cloudvault.dev;

import com.cloudvault.common.ApiException;
import com.cloudvault.common.AppProperties;
import com.cloudvault.domain.NotificationLog;
import com.cloudvault.repo.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Dev-only email outbox so password reset / invitation flows can be exercised without an email provider. */
@RestController
@RequestMapping("/api/v1/dev")
@RequiredArgsConstructor
public class DevController {
    private final NotificationRepository notifications;
    private final AppProperties props;

    @GetMapping("/outbox")
    public List<NotificationLog> outbox() {
        if (!props.isDev()) throw ApiException.notFound("Endpoint");
        return notifications.findTop50ByOrderByCreatedAtDesc();
    }
}
