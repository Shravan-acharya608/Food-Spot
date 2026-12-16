package com.foodspot.repository;

import com.foodspot.model.PreparationSchedule;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class PreparationScheduleRepository {

    public static final String COLLECTION = "preparationSchedules";

    private final FirestoreRepositorySupport support;

    public PreparationScheduleRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public PreparationSchedule save(PreparationSchedule schedule) {
        support.setDoc(COLLECTION, schedule.getId(), schedule);
        return schedule;
    }

    public Optional<PreparationSchedule> findByOrderId(String orderId) {
        List<PreparationSchedule> list = support.getWhereEqual(COLLECTION, "orderId", orderId, PreparationSchedule.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<PreparationSchedule> findByRestaurantId(String restaurantId) {
        List<PreparationSchedule> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, PreparationSchedule.class);
        list.sort(Comparator.comparingLong(PreparationSchedule::getScheduledPrepStartAt));
        return list;
    }
}
