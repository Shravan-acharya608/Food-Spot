package com.foodspot.repository;

import com.foodspot.model.QrAnalyticsEvent;
import com.foodspot.model.QrCodeRecord;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class QrRepository {

    public static final String QR_CODES = "qrCodes";
    public static final String QR_EVENTS = "qrAnalyticsEvents";

    private final FirestoreRepositorySupport support;

    public QrRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public QrCodeRecord saveQr(QrCodeRecord record) {
        support.setDoc(QR_CODES, record.getToken(), record);
        return record;
    }

    public Optional<QrCodeRecord> findByToken(String token) {
        return support.getById(QR_CODES, token, QrCodeRecord.class);
    }

    public List<QrCodeRecord> findByRestaurantId(String restaurantId) {
        return support.getWhereEqual(QR_CODES, "restaurantId", restaurantId, QrCodeRecord.class);
    }

    public void saveAnalyticsEvent(QrAnalyticsEvent event) {
        support.setDoc(QR_EVENTS, event.getId(), event);
    }

    public List<QrAnalyticsEvent> findAnalyticsByRestaurantId(String restaurantId) {
        return support.getWhereEqual(QR_EVENTS, "restaurantId", restaurantId, QrAnalyticsEvent.class);
    }
}
