package com.foodspot.repository;

import com.foodspot.model.WhatsAppSession;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class WhatsAppSessionRepository {

    public static final String COLLECTION = "whatsappSessions";

    private final FirestoreRepositorySupport support;

    public WhatsAppSessionRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<WhatsAppSession> findByPhone(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return Optional.empty();
        }
        return support.getById(COLLECTION, normalizePhoneKey(phoneNumber), WhatsAppSession.class);
    }

    public WhatsAppSession save(WhatsAppSession session) {
        String key = normalizePhoneKey(session.getPhoneNumber());
        session.setPhoneNumber(key);
        support.setDoc(COLLECTION, key, session);
        return session;
    }

    private String normalizePhoneKey(String phone) {
        return phone.replaceAll("[^0-9+]", "");
    }
}
