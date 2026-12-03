package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.DeliveryStatusRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.invoice.PdfInvoiceGenerator;
import com.foodspot.model.*;
import com.foodspot.qr.QrCodeGenerator;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.DeliveryService;
import com.foodspot.service.NotificationService;
import com.foodspot.service.QrService;
import com.foodspot.utility.CryptoUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QrTableAndDeliveryServiceTest {

    @Mock private QrRepository qrRepository;
    @Mock private RestaurantRepository restaurantRepository;
    @Mock private TableRepository tableRepository;
    @Mock private DineInSessionRepository sessionRepository;
    @Mock private PermissionGuard permissionGuard;
    @Mock private DeliveryRepository deliveryRepository;
    @Mock private UserRepository userRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private NotificationService notificationService;

    @Test
    void disabledQrTokenIsRejected() {
        QrService qrService = new QrService(
                qrRepository, restaurantRepository, tableRepository, sessionRepository,
                permissionGuard, new QrCodeGenerator(), new AppProperties());

        QrCodeRecord disabled = new QrCodeRecord();
        disabled.setToken("tok_123");
        disabled.setActive(false);

        when(qrRepository.findByToken("tok_123")).thenReturn(Optional.of(disabled));
        assertThrows(BadRequestException.class, () -> qrService.validatePublicQrToken("tok_123"));
    }

    @Test
    void deliveryPartnerCannotAccessAnotherPartnersAssignmentAndRequiresValidOtp() {
        DeliveryService service = new DeliveryService(
                deliveryRepository, userRepository, orderRepository, notificationService, permissionGuard);

        DeliveryAssignment da = new DeliveryAssignment();
        da.setId("del_1");
        da.setOrderId("ord_1");
        da.setDeliveryPartnerUid("partner_1");
        da.setDeliveryOtpHash(CryptoUtils.sha256Hex("4829"));
        da.setStatus(DeliveryAssignmentStatus.OUT_FOR_DELIVERY);

        Order ord = new Order();
        ord.setId("ord_1");
        ord.setOrderNumber("FS-2026-1");
        ord.setCustomerUid("cust_1");
        ord.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY);

        UserProfile p2 = new UserProfile();
        p2.setUid("partner_2");
        p2.setRoles(List.of(UserRole.DELIVERY_PARTNER));
        AuthenticatedUser partner2 = new AuthenticatedUser(p2, true);

        UserProfile p1 = new UserProfile();
        p1.setUid("partner_1");
        p1.setRoles(List.of(UserRole.DELIVERY_PARTNER));
        AuthenticatedUser partner1 = new AuthenticatedUser(p1, true);

        when(deliveryRepository.findById("del_1")).thenReturn(Optional.of(da));
        when(orderRepository.findById("ord_1")).thenReturn(Optional.of(ord));
        when(deliveryRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> inv.getArgument(0));

        DeliveryStatusRequest wrongPartnerReq = new DeliveryStatusRequest();
        wrongPartnerReq.setStatus(DeliveryAssignmentStatus.DELIVERED);
        wrongPartnerReq.setOtp("4829");
        assertThrows(ForbiddenException.class,
                () -> service.updateAssignmentStatus(partner2, "del_1", wrongPartnerReq));

        DeliveryStatusRequest wrongOtpReq = new DeliveryStatusRequest();
        wrongOtpReq.setStatus(DeliveryAssignmentStatus.DELIVERED);
        wrongOtpReq.setOtp("0000");
        assertThrows(BadRequestException.class,
                () -> service.updateAssignmentStatus(partner1, "del_1", wrongOtpReq));

        DeliveryStatusRequest validReq = new DeliveryStatusRequest();
        validReq.setStatus(DeliveryAssignmentStatus.DELIVERED);
        validReq.setOtp("4829");
        DeliveryAssignment delivered = service.updateAssignmentStatus(partner1, "del_1", validReq);
        assertEquals(DeliveryAssignmentStatus.DELIVERED, delivered.getStatus());
        assertEquals(PaymentStatus.SUCCESS, ord.getPaymentStatus());
    }

    @Test
    void zxingQrAndOpenPdfInvoiceGenerateValidBytes() {
        QrCodeGenerator qrGen = new QrCodeGenerator();
        byte[] png = qrGen.generatePng("https://foodspot.example.com/public-order.html?slug=test", 256);
        assertTrue(png.length > 100);
        // PNG magic header
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 0x50, png[1]);

        Order order = new Order();
        order.setOrderNumber("FS-2026-0001");
        order.setInvoiceNumber("INV-2026-0001");
        order.setRestaurantName("FoodSpot Bistro");
        order.setCustomerName("Asha");
        order.setOrderType(OrderType.TAKEAWAY);
        order.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        order.setPaymentStatus(PaymentStatus.SUCCESS);
        order.setCreatedAt(System.currentTimeMillis());
        OrderItemSnapshot snap = new OrderItemSnapshot();
        snap.setItemName("Paneer Wrap");
        snap.setQuantity(2);
        snap.setEffectiveUnitPrice(150.0);
        snap.setLineTotal(300.0);
        order.setItemsSnapshot(List.of(snap));
        order.setSubtotal(300.0);
        order.setTax(15.0);
        order.setTotal(315.0);

        byte[] pdf = new PdfInvoiceGenerator().generateInvoicePdf(order);
        assertTrue(pdf.length > 500);
        assertEquals('%', (char) pdf[0]);
        assertEquals('P', (char) pdf[1]);
        assertEquals('D', (char) pdf[2]);
        assertEquals('F', (char) pdf[3]);
    }
}
