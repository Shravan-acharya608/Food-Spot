package com.foodspot.repository;

import com.foodspot.model.Reservation;
import com.google.cloud.firestore.Transaction;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class ReservationRepository {

    public static final String COLLECTION = "reservations";

    private final FirestoreRepositorySupport support;

    public ReservationRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Reservation save(Reservation reservation) {
        support.setDoc(COLLECTION, reservation.getId(), reservation);
        return reservation;
    }

    public Optional<Reservation> findById(String reservationId) {
        return support.getById(COLLECTION, reservationId, Reservation.class);
    }

    public List<Reservation> findByCustomerUid(String customerUid) {
        List<Reservation> list = support.getWhereEqual(COLLECTION, "customerUid", customerUid, Reservation.class);
        list.sort(Comparator.comparingLong(Reservation::getCreatedAt).reversed());
        return list;
    }

    public List<Reservation> findByRestaurantId(String restaurantId) {
        List<Reservation> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, Reservation.class);
        list.sort(Comparator.comparingLong(Reservation::getCreatedAt).reversed());
        return list;
    }

    public <T> T runInTransaction(Transaction.Function<T> fn) {
        return support.runTransaction(fn);
    }

    public com.google.cloud.firestore.Firestore db() {
        return support.db();
    }
}
