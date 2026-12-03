package com.foodspot.repository;

import com.foodspot.model.DineInSession;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class DineInSessionRepository {

    public static final String COLLECTION = "dineInSessions";

    private final FirestoreRepositorySupport support;

    public DineInSessionRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public DineInSession save(DineInSession session) {
        support.setDoc(COLLECTION, session.getId(), session);
        return session;
    }

    public Optional<DineInSession> findById(String sessionId) {
        return support.getById(COLLECTION, sessionId, DineInSession.class);
    }

    public List<DineInSession> findByRestaurantId(String restaurantId) {
        return support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, DineInSession.class);
    }
}
