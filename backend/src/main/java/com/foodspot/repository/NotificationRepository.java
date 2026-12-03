package com.foodspot.repository;

import com.foodspot.model.AppNotification;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class NotificationRepository {

    public static final String COLLECTION = "notifications";

    private final FirestoreRepositorySupport support;

    public NotificationRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public AppNotification save(AppNotification notification) {
        support.setDoc(COLLECTION, notification.getId(), notification);
        return notification;
    }

    public Optional<AppNotification> findById(String id) {
        return support.getById(COLLECTION, id, AppNotification.class);
    }

    public List<AppNotification> findByRecipientUid(String recipientUid) {
        List<AppNotification> list = support.getWhereEqual(COLLECTION, "recipientUid", recipientUid, AppNotification.class);
        list.sort(Comparator.comparingLong(AppNotification::getCreatedAt).reversed());
        return list;
    }
}
