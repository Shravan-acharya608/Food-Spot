package com.foodspot.repository;

import com.foodspot.model.Order;
import com.foodspot.model.OrderStatusHistory;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class OrderRepository {

    public static final String COLLECTION = "orders";
    public static final String STATUS_HISTORY = "statusHistory";

    private final FirestoreRepositorySupport support;

    public OrderRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Order save(Order order) {
        support.setDoc(COLLECTION, order.getId(), order);
        return order;
    }

    public Optional<Order> findById(String orderId) {
        return support.getById(COLLECTION, orderId, Order.class);
    }

    public Optional<Order> findByIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        List<Order> list = support.getWhereEqual(COLLECTION, "idempotencyKey", idempotencyKey, Order.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<Order> findByCustomerUid(String customerUid) {
        List<Order> list = support.getWhereEqual(COLLECTION, "customerUid", customerUid, Order.class);
        list.sort(Comparator.comparingLong(Order::getCreatedAt).reversed());
        return list;
    }

    public List<Order> findByRestaurantId(String restaurantId) {
        List<Order> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, Order.class);
        list.sort(Comparator.comparingLong(Order::getCreatedAt).reversed());
        return list;
    }

    public List<Order> findByDineInSessionId(String sessionId) {
        List<Order> list = support.getWhereEqual(COLLECTION, "dineInSessionId", sessionId, Order.class);
        list.sort(Comparator.comparingLong(Order::getCreatedAt).reversed());
        return list;
    }

    public List<Order> findAll() {
        List<Order> list = support.getAll(COLLECTION, Order.class);
        list.sort(Comparator.comparingLong(Order::getCreatedAt).reversed());
        return list;
    }

    public void addStatusHistory(String orderId, OrderStatusHistory entry) {
        support.setSubDoc(COLLECTION, orderId, STATUS_HISTORY, entry.getId(), entry);
    }

    public List<OrderStatusHistory> findStatusHistory(String orderId) {
        List<OrderStatusHistory> list = support.getSubCollection(COLLECTION, orderId, STATUS_HISTORY, OrderStatusHistory.class);
        list.sort(Comparator.comparingLong(OrderStatusHistory::getTimestamp));
        return list;
    }
}
