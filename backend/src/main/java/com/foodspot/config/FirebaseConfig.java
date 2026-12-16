package com.foodspot.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.cloud.FirestoreClient;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.messaging.FirebaseMessaging;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

@Configuration
public class FirebaseConfig {

    private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

    private final AppProperties properties;
    private volatile boolean configured = false;

    public FirebaseConfig(AppProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void initialize() {
        if (!FirebaseApp.getApps().isEmpty()) {
            this.configured = true;
            return;
        }
        try {
            GoogleCredentials credentials = loadCredentials();
            if (credentials == null) {
                log.warn("Firebase Admin credentials are not configured. Set FIREBASE_SERVICE_ACCOUNT_PATH or FIREBASE_SERVICE_ACCOUNT_JSON to enable Firestore, Firebase Auth verification, and FCM.");
                this.configured = false;
                return;
            }
            FirebaseOptions.Builder builder = FirebaseOptions.builder()
                    .setCredentials(credentials);
            if (properties.getFirebaseProjectId() != null && !properties.getFirebaseProjectId().isBlank()) {
                builder.setProjectId(properties.getFirebaseProjectId().trim());
            }
            if (properties.getFirebaseDatabaseUrl() != null && !properties.getFirebaseDatabaseUrl().isBlank()) {
                builder.setDatabaseUrl(properties.getFirebaseDatabaseUrl().trim());
            }
            FirebaseApp.initializeApp(builder.build());
            this.configured = true;
            log.info("Firebase Admin SDK initialized successfully for project '{}'.",
                    properties.getFirebaseProjectId() == null || properties.getFirebaseProjectId().isBlank()
                            ? "(from service account)" : properties.getFirebaseProjectId());
            logProductionReadinessSummary();
        } catch (Exception ex) {
            this.configured = false;
            log.error("Failed to initialize Firebase Admin SDK: {}", ex.getMessage());
        }
    }

    private void logProductionReadinessSummary() {
        if (!properties.isQrSecretStrong()) {
            log.warn("QR_HMAC_SECRET is unset or shorter than 32 chars. Configure a strong random secret in environment variables.");
        }
        if (!properties.isRazorpayConfigured()) {
            log.warn("Razorpay keys are not configured. Online payments will stay unavailable (demo mode: {}).",
                    properties.isDemoPaymentEnabled());
        } else if (properties.getRazorpayWebhookSecret() == null || properties.getRazorpayWebhookSecret().isBlank()) {
            log.warn("PAYMENT_WEBHOOK_SECRET is unset; Razorpay webhook signature checks will fail until set.");
        }
        if (properties.isWhatsappConfigured() && (properties.getWhatsappAppSecret() == null || properties.getWhatsappAppSecret().isBlank())) {
            log.warn("WHATSAPP_APP_SECRET is unset; incoming Meta WhatsApp webhook POSTs will be rejected unless signature validation is configured.");
        }
        if (!properties.isWhatsappBusinessNumberConfigured()) {
            log.info("WHATSAPP_BUSINESS_NUMBER not configured globally; restaurant-specific WhatsApp links fall back to each restaurant's configured WhatsApp/contact phone.");
        }
    }

    private GoogleCredentials loadCredentials() throws IOException {
        String rawJson = properties.getFirebaseServiceAccountJson();
        if (rawJson != null && !rawJson.isBlank()) {
            String trimmed = rawJson.trim();
            byte[] jsonBytes = trimmed.startsWith("{")
                    ? trimmed.getBytes(StandardCharsets.UTF_8)
                    : Base64.getDecoder().decode(trimmed);
            try (InputStream is = new ByteArrayInputStream(jsonBytes)) {
                return GoogleCredentials.fromStream(is);
            }
        }
        String pathValue = properties.getFirebaseServiceAccountPath();
        if (pathValue != null && !pathValue.isBlank()) {
            Path path = Path.of(pathValue.trim());
            if (Files.exists(path) && Files.isRegularFile(path)) {
                try (InputStream is = new FileInputStream(path.toFile())) {
                    return GoogleCredentials.fromStream(is);
                }
            }
            log.warn("FIREBASE_SERVICE_ACCOUNT_PATH does not exist at '{}'.", pathValue);
        }
        return null;
    }

    public boolean isConfigured() {
        return configured && !FirebaseApp.getApps().isEmpty();
    }

    public Firestore getFirestore() {
        if (!isConfigured()) {
            return null;
        }
        return FirestoreClient.getFirestore();
    }

    public FirebaseAuth getFirebaseAuth() {
        if (!isConfigured()) {
            return null;
        }
        return FirebaseAuth.getInstance();
    }

    public FirebaseMessaging getFirebaseMessaging() {
        if (!isConfigured()) {
            return null;
        }
        return FirebaseMessaging.getInstance();
    }

    public FirebaseDatabase getDatabase() {
        if (!isConfigured() || properties.getFirebaseDatabaseUrl() == null || properties.getFirebaseDatabaseUrl().isBlank()) {
            return null;
        }
        return FirebaseDatabase.getInstance();
    }
}
