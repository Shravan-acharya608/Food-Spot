package com.foodspot.repository;

import com.foodspot.model.KitchenAnnouncement;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class KitchenAnnouncementRepository {

    public static final String COLLECTION = "kitchenAnnouncements";

    private final FirestoreRepositorySupport support;

    public KitchenAnnouncementRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public KitchenAnnouncement save(KitchenAnnouncement announcement) {
        support.setDoc(COLLECTION, announcement.getId(), announcement);
        return announcement;
    }

    public Optional<KitchenAnnouncement> findById(String id) {
        return support.getById(COLLECTION, id, KitchenAnnouncement.class);
    }

    public Optional<KitchenAnnouncement> findByDedupeKey(String dedupeKey) {
        if (dedupeKey == null || dedupeKey.isBlank()) {
            return Optional.empty();
        }
        List<KitchenAnnouncement> list = support.getWhereEqual(COLLECTION, "dedupeKey", dedupeKey, KitchenAnnouncement.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<KitchenAnnouncement> findByRestaurantId(String restaurantId) {
        List<KitchenAnnouncement> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, KitchenAnnouncement.class);
        list.sort(Comparator.comparingLong(KitchenAnnouncement::getCreatedAt).reversed());
        return list;
    }
}
