package com.cloudvault.notification;

import com.cloudvault.domain.NotificationLog;
import com.cloudvault.domain.User;
import com.cloudvault.repo.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Records outbound notifications. Wire an email provider (OCI Email Delivery, SES, Postmark) behind
 * {@link #deliver} for production; in dev the "outbox" is visible at /api/v1/dev/outbox.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationRepository repo;

    /** category: security (always sent), billing, shareActivity, storageAlerts */
    public void notify(User user, String category, String subject, String body) {
        boolean always = "security".equals(category);
        Object pref = user.getNotificationPrefs() == null ? null : user.getNotificationPrefs().get(category);
        if (!always && Boolean.FALSE.equals(pref)) return;
        if (!always && Boolean.FALSE.equals(user.getNotificationPrefs().get("email"))) return;
        send(user, user.getEmail(), subject, body);
    }

    public void sendToAddress(String email, String subject, String body) {
        send(null, email, subject, body);
    }

    private void send(User user, String email, String subject, String body) {
        NotificationLog n = new NotificationLog();
        n.setUserId(user == null ? null : user.getId());
        n.setChannel("EMAIL");
        n.setRecipient(email);
        n.setSubject(subject);
        n.setBody(body);
        repo.save(n);
        deliver(n);
    }

    protected void deliver(NotificationLog n) {
        log.info("[email] to={} subject=\"{}\"", n.getRecipient(), n.getSubject());
    }
}
