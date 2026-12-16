package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.DeliveryStatusRequest;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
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

    @Test
    void commonRestaurantQrSupportsManualTableSelectionAndPreventsSessionHijacking() {
        QrService qrService = new QrService(
                qrRepository, restaurantRepository, tableRepository, sessionRepository,
                permissionGuard, new QrCodeGenerator(), new AppProperties());

        QrCodeRecord commonQr = new QrCodeRecord();
        commonQr.setToken("common_tok");
        commonQr.setType("RESTAURANT");
        commonQr.setRestaurantId("rest_1");
        commonQr.setActive(true);

        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setName("Spice Spot");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        rest.getOrderingOptions().setDineInAvailable(true);

        RestaurantTable table4 = new RestaurantTable();
        table4.setId("tbl_4");
        table4.setRestaurantId("rest_1");
        table4.setTableNumber("4");
        table4.setStatus(TableStatus.AVAILABLE);
        table4.setActive(true);

        UserProfile p1 = new UserProfile();
        p1.setUid("cust_1");
        p1.setRoles(List.of(UserRole.CUSTOMER));
        AuthenticatedUser cust1 = new AuthenticatedUser(p1, true);

        UserProfile p2 = new UserProfile();
        p2.setUid("cust_2");
        p2.setRoles(List.of(UserRole.CUSTOMER));
        AuthenticatedUser cust2 = new AuthenticatedUser(p2, true);

        when(qrRepository.findByToken("common_tok")).thenReturn(Optional.of(commonQr));
        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.of(rest));
        when(tableRepository.findById("rest_1", "tbl_4")).thenReturn(Optional.of(table4));
        when(sessionRepository.findByRestaurantId("rest_1")).thenReturn(List.of());
        when(sessionRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> inv.getArgument(0));

        DineInSessionRequest req = new DineInSessionRequest();
        req.setQrToken("common_tok");
        req.setTableId("tbl_4");

        DineInSession created = qrService.openOrResumeDineInSession(req, cust1);
        assertEquals("4", created.getTableNumber());
        assertEquals("cust_1", created.getCustomerUid());
        assertNotNull(created.getSessionSecret());

        // Second customer trying to assign themselves to already-occupied Table 4 is rejected
        when(sessionRepository.findByRestaurantId("rest_1")).thenReturn(List.of(created));
        assertThrows(ConflictException.class, () -> qrService.openOrResumeDineInSession(req, cust2));

        // Unauthorized caller cannot read another customer's table session orders
        assertThrows(ForbiddenException.class, () -> qrService.verifySessionCaller(created, "wrong_secret", cust2));
        assertDoesNotThrow(() -> qrService.verifySessionCaller(created, created.getSessionSecret(), null));
    }

    @Test
    void websiteGoogleQrAndPngPosterGenerateValidOutput() {
        AppProperties props = new AppProperties();
        props.setFrontendPublicUrl("https://food-spot.web.app");
        QrService qrService = new QrService(
                qrRepository, restaurantRepository, tableRepository, sessionRepository,
                permissionGuard, new QrCodeGenerator(), props);

        Restaurant rest = new Restaurant();
        rest.setId("rest_g1");
        rest.setName("Street Chaat Express");
        rest.setSlug("street-chaat-express");

        UserProfile ownerProf = new UserProfile();
        ownerProf.setUid("owner_g1");
        ownerProf.setRoles(List.of(UserRole.RESTAURANT_OWNER));
        AuthenticatedUser owner = new AuthenticatedUser(ownerProf, true);

        when(permissionGuard.requireRestaurantAccess(owner, "rest_g1", StaffPermission.MANAGE_QR)).thenReturn(rest);

        java.util.Map<String, Object> details = qrService.getWebsiteQrDetails(owner, "rest_g1");
        assertEquals("https://food-spot.web.app/restaurant-details.html?slug=street-chaat-express&source=google_qr", details.get("websiteUrl"));

        byte[] png = qrService.renderWebsiteQrPng(owner, "rest_g1");
        byte[] pdf = qrService.renderWebsiteQrPdf(owner, "rest_g1");
        assertTrue(png.length > 200);
        assertEquals((byte) 0x89, png[0]);
        assertTrue(pdf.length > 500);
    }
}
