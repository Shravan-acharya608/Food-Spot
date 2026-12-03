package com.foodspot.repository;

import com.foodspot.model.DeliveryAssignment;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class DeliveryRepository {

    public static final String COLLECTION = "deliveryAssignments";

    private final FirestoreRepositorySupport support;

    public DeliveryRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public DeliveryAssignment save(DeliveryAssignment assignment) {
        support.setDoc(COLLECTION, assignment.getId(), assignment);
        return assignment;
    }

    public Optional<DeliveryAssignment> findById(String assignmentId) {
        return support.getById(COLLECTION, assignmentId, DeliveryAssignment.class);
    }

    public Optional<DeliveryAssignment> findByOrderId(String orderId) {
        List<DeliveryAssignment> list = support.getWhereEqual(COLLECTION, "orderId", orderId, DeliveryAssignment.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<DeliveryAssignment> findByDeliveryPartnerUid(String partnerUid) {
        List<DeliveryAssignment> list = support.getWhereEqual(COLLECTION, "deliveryPartnerUid", partnerUid, DeliveryAssignment.class);
        list.sort(Comparator.comparingLong(DeliveryAssignment::getCreatedAt).reversed());
        return list;
    }

    public List<DeliveryAssignment> findAll() {
        List<DeliveryAssignment> list = support.getAll(COLLECTION, DeliveryAssignment.class);
        list.sort(Comparator.comparingLong(DeliveryAssignment::getCreatedAt).reversed());
        return list;
    }
}
