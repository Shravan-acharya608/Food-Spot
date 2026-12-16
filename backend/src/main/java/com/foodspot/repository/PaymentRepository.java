package com.foodspot.repository;

import com.foodspot.model.PaymentRecord;
import com.foodspot.model.RefundRecord;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class PaymentRepository {

    public static final String PAYMENTS = "payments";
    public static final String REFUNDS = "refunds";

    private final FirestoreRepositorySupport support;

    public PaymentRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public PaymentRecord savePayment(PaymentRecord record) {
        support.setDoc(PAYMENTS, record.getId(), record);
        return record;
    }

    public Optional<PaymentRecord> findPaymentById(String paymentId) {
        return support.getById(PAYMENTS, paymentId, PaymentRecord.class);
    }

    public Optional<PaymentRecord> findPaymentByOrderId(String orderId) {
        List<PaymentRecord> list = support.getWhereEqual(PAYMENTS, "orderId", orderId, PaymentRecord.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public Optional<PaymentRecord> findPaymentByGatewayOrderId(String gatewayOrderId) {
        List<PaymentRecord> list = support.getWhereEqual(PAYMENTS, "gatewayOrderId", gatewayOrderId, PaymentRecord.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<PaymentRecord> findPaymentsByCustomerUid(String customerUid) {
        List<PaymentRecord> list = support.getWhereEqual(PAYMENTS, "customerUid", customerUid, PaymentRecord.class);
        list.sort(Comparator.comparingLong(PaymentRecord::getCreatedAt).reversed());
        return list;
    }

    public List<PaymentRecord> findPaymentsByRestaurantId(String restaurantId) {
        List<PaymentRecord> list = support.getWhereEqual(PAYMENTS, "restaurantId", restaurantId, PaymentRecord.class);
        list.sort(Comparator.comparingLong(PaymentRecord::getCreatedAt).reversed());
        return list;
    }

    public List<PaymentRecord> findAllPayments() {
        List<PaymentRecord> list = support.getAll(PAYMENTS, PaymentRecord.class);
        list.sort(Comparator.comparingLong(PaymentRecord::getCreatedAt).reversed());
        return list;
    }

    public RefundRecord saveRefund(RefundRecord refund) {
        support.setDoc(REFUNDS, refund.getId(), refund);
        return refund;
    }

    public List<RefundRecord> findRefundsByOrderId(String orderId) {
        return support.getWhereEqual(REFUNDS, "orderId", orderId, RefundRecord.class);
    }

    public List<RefundRecord> findAllRefunds() {
        List<RefundRecord> list = support.getAll(REFUNDS, RefundRecord.class);
        list.sort(Comparator.comparingLong(RefundRecord::getCreatedAt).reversed());
        return list;
    }
}
