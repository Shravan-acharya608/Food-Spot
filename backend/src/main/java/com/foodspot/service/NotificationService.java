package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.AppNotification;
import com.foodspot.model.UserProfile;
import com.foodspot.repository.NotificationRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.utility.IdGenerator;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final FirebaseConfig firebaseConfig;
    private final AppProperties properties;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            FirebaseConfig firebaseConfig,
            AppProperties properties) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.firebaseConfig = firebaseConfig;
        this.properties = properties;
    }

    public AppNotification notifyUser(String recipientUid, String title, String body, String type, String relatedEntityId) {
        if (recipientUid == null || recipientUid.isBlank() || recipientUid.startsWith("guest_")) {
            return null;
        }
        AppNotification item = new AppNotification();
        item.setId(IdGenerator.shortId("ntf"));
        item.setRecipientUid(recipientUid);
        item.setTitle(title);
        item.setBody(body);
        item.setType(type);
        item.setRelatedEntityId(relatedEntityId);
        item.setRead(false);
        item.setCreatedAt(System.currentTimeMillis());

        notificationRepository.save(item);
        dispatchFcmIfAvailable(recipientUid, title, body, type, relatedEntityId);
        return item;
    }

    public List<AppNotification> listForUser(String uid) {
        return notificationRepository.findByRecipientUid(uid);
    }

    public AppNotification markRead(String uid, String notificationId) {
        AppNotification item = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!uid.equals(item.getRecipientUid())) {
            throw new ForbiddenException("Cannot modify another user's notification");
        }
        item.setRead(true);
        return notificationRepository.save(item);
    }

    public int markAllRead(String uid) {
        List<AppNotification> all = notificationRepository.findByRecipientUid(uid);
        int count = 0;
        for (AppNotification n : all) {
            if (!n.isRead()) {
                n.setRead(true);
                notificationRepository.save(n);
                count++;
            }
        }
        return count;
    }

    public boolean sendOptionalTransactionalEmail(String toEmail, String subject, String textBody) {
        if (!properties.isEmailProviderConfigured() || toEmail == null || toEmail.isBlank()) {
            return false;
        }
        try {
            String payload = "{\"from\":\"" + escapeJson(properties.getEmailFrom()) + "\","
                    + "\"to\":[\"" + escapeJson(toEmail) + "\"],"
                    + "\"subject\":\"" + escapeJson(subject) + "\","
                    + "\"text\":\"" + escapeJson(textBody) + "\"}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getEmailApiUrl()))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + properties.getEmailApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            log.warn("Optional HTTPS email dispatch failed: {}", ex.getMessage());
            return false;
        }
    }

    private void dispatchFcmIfAvailable(String recipientUid, String title, String body, String type, String relatedEntityId) {
        FirebaseMessaging messaging = firebaseConfig.getFirebaseMessaging();
        if (messaging == null) {
            return;
        }
        userRepository.findByUid(recipientUid).ifPresent(user -> {
            List<String> tokens = user.getFcmTokens();
            if (tokens == null || tokens.isEmpty()) {
                return;
            }
            for (String token : tokens) {
                if (token == null || token.isBlank()) continue;
                try {
                    Message msg = Message.builder()
                            .setToken(token)
                            .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                            .putAllData(Map.of(
                                    "type", type != null ? type : "GENERAL",
                                    "relatedEntityId", relatedEntityId != null ? relatedEntityId : ""
                            ))
                            .build();
                    messaging.send(msg);
                } catch (Exception ex) {
                    log.debug("FCM send skipped for token on {}: {}", recipientUid, ex.getMessage());
                }
            }
        });
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
