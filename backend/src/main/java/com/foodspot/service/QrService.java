package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.qr.QrCodeGenerator;
import com.foodspot.repository.DineInSessionRepository;
import com.foodspot.repository.QrRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.TableRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class QrService {

    private final QrRepository qrRepository;
    private final RestaurantRepository restaurantRepository;
    private final TableRepository tableRepository;
    private final DineInSessionRepository sessionRepository;
    private final PermissionGuard permissionGuard;
    private final QrCodeGenerator qrCodeGenerator;
    private final AppProperties properties;

    public QrService(
            QrRepository qrRepository,
            RestaurantRepository restaurantRepository,
            TableRepository tableRepository,
            DineInSessionRepository sessionRepository,
            PermissionGuard permissionGuard,
            QrCodeGenerator qrCodeGenerator,
            AppProperties properties) {
        this.qrRepository = qrRepository;
        this.restaurantRepository = restaurantRepository;
        this.tableRepository = tableRepository;
        this.sessionRepository = sessionRepository;
        this.permissionGuard = permissionGuard;
        this.qrCodeGenerator = qrCodeGenerator;
        this.properties = properties;
    }

    public QrCodeRecord generateOrRegenerateRestaurantQr(AuthenticatedUser user, String restaurantId, boolean regenerate) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        List<QrCodeRecord> existing = qrRepository.findByRestaurantId(restaurantId).stream()
                .filter(q -> "RESTAURANT".equals(q.getType()))
                .toList();

        if (!regenerate) {
            Optional<QrCodeRecord> active = existing.stream().filter(QrCodeRecord::isActive).findFirst();
            if (active.isPresent()) {
                return active.get();
            }
        } else {
            for (QrCodeRecord old : existing) {
                if (old.isActive()) {
                    old.setActive(false);
                    old.setUpdatedAt(System.currentTimeMillis());
                    qrRepository.saveQr(old);
                }
            }
        }

        long now = System.currentTimeMillis();
        String token = IdGenerator.secureToken(24);
        QrCodeRecord qr = new QrCodeRecord();
        qr.setToken(token);
        qr.setType("RESTAURANT");
        qr.setRestaurantId(restaurantId);
        qr.setRestaurantSlug(r.getSlug());
        qr.setTargetUrl(buildPublicRestaurantUrl(r.getSlug(), null));
        qr.setActive(true);
        qr.setCreatedAt(now);
        qr.setUpdatedAt(now);
        return qrRepository.saveQr(qr);
    }

    public QrCodeRecord getRestaurantQr(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        return qrRepository.findByRestaurantId(restaurantId).stream()
                .filter(q -> "RESTAURANT".equals(q.getType()) && q.isActive())
                .findFirst()
                .orElseGet(() -> generateOrRegenerateRestaurantQr(user, restaurantId, false));
    }

    public QrCodeRecord setRestaurantQrStatus(AuthenticatedUser user, String restaurantId, boolean active) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        QrCodeRecord qr = qrRepository.findByRestaurantId(restaurantId).stream()
                .filter(q -> "RESTAURANT".equals(q.getType()))
                .max(Comparator.comparingLong(QrCodeRecord::getCreatedAt))
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant QR not generated yet"));
        qr.setActive(active);
        qr.setUpdatedAt(System.currentTimeMillis());
        return qrRepository.saveQr(qr);
    }

    public QrCodeRecord generateTableQr(AuthenticatedUser user, String restaurantId, String tableId, boolean regenerate) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        RestaurantTable table = tableRepository.findById(restaurantId, tableId)
                .orElseThrow(() -> new ResourceNotFoundException("Table not found"));

        if (!regenerate && table.getQrTokenReference() != null) {
            Optional<QrCodeRecord> existing = qrRepository.findByToken(table.getQrTokenReference());
            if (existing.isPresent() && existing.get().isActive()) {
                return existing.get();
            }
        }
        if (table.getQrTokenReference() != null) {
            qrRepository.findByToken(table.getQrTokenReference()).ifPresent(old -> {
                old.setActive(false);
                old.setUpdatedAt(System.currentTimeMillis());
                qrRepository.saveQr(old);
            });
        }

        long now = System.currentTimeMillis();
        String token = IdGenerator.secureToken(24);
        QrCodeRecord qr = new QrCodeRecord();
        qr.setToken(token);
        qr.setType("TABLE");
        qr.setRestaurantId(restaurantId);
        qr.setRestaurantSlug(r.getSlug());
        qr.setTableId(tableId);
        qr.setTableNumber(table.getTableNumber());
        qr.setTargetUrl(buildPublicRestaurantUrl(r.getSlug(), token));
        qr.setActive(true);
        qr.setCreatedAt(now);
        qr.setUpdatedAt(now);
        qrRepository.saveQr(qr);

        table.setQrTokenReference(token);
        tableRepository.save(restaurantId, table);
        return qr;
    }

    public QrCodeRecord deactivateTableQr(AuthenticatedUser user, String restaurantId, String tableId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        RestaurantTable table = tableRepository.findById(restaurantId, tableId)
                .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
        if (table.getQrTokenReference() == null) {
            throw new ResourceNotFoundException("No QR token assigned to table");
        }
        QrCodeRecord qr = qrRepository.findByToken(table.getQrTokenReference())
                .orElseThrow(() -> new ResourceNotFoundException("QR record not found"));
        qr.setActive(false);
        qr.setUpdatedAt(System.currentTimeMillis());
        return qrRepository.saveQr(qr);
    }

    public byte[] renderQrPng(AuthenticatedUser user, String restaurantId, String token) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        QrCodeRecord qr = qrRepository.findByToken(token)
                .filter(q -> restaurantId.equals(q.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("QR token not found"));
        return qrCodeGenerator.generatePng(qr.getTargetUrl(), 360);
    }

    public byte[] renderQrPdf(AuthenticatedUser user, String restaurantId, String token) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        QrCodeRecord qr = qrRepository.findByToken(token)
                .filter(q -> restaurantId.equals(q.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("QR token not found"));
        String label = "TABLE".equals(qr.getType()) ? "Table " + qr.getTableNumber() : "Public Ordering Menu";
        return qrCodeGenerator.generatePrintablePdf(r.getName(), label, qr.getTargetUrl());
    }

    public Map<String, Object> validatePublicQrToken(String token) {
        QrCodeRecord qr = qrRepository.findByToken(token)
                .orElseThrow(() -> new BadRequestException("INVALID_QR", "Invalid QR code"));
        if (!qr.isActive()) {
            throw new BadRequestException("QR_DISABLED", "This QR ordering link has been deactivated");
        }
        Restaurant r = restaurantRepository.findById(qr.getRestaurantId())
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive()) {
            throw new BadRequestException("RESTAURANT_INACTIVE", "This restaurant is not currently active");
        }

        qr.setScanCount(qr.getScanCount() + 1);
        qr.setUpdatedAt(System.currentTimeMillis());
        qrRepository.saveQr(qr);

        String eventType = "TABLE".equals(qr.getType()) ? "TABLE_QR_SCAN" : "RESTAURANT_QR_SCAN";
        OrderSource source = "TABLE".equals(qr.getType()) ? OrderSource.TABLE_QR : OrderSource.RESTAURANT_QR;
        recordEvent(r.getId(), qr.getTableId(), token, eventType, source, null);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", qr.getType());
        payload.put("restaurantId", r.getId());
        payload.put("restaurantSlug", r.getSlug());
        payload.put("restaurantName", r.getName());
        payload.put("source", source.name());
        if ("TABLE".equals(qr.getType())) {
            RestaurantTable table = tableRepository.findById(r.getId(), qr.getTableId())
                    .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
            if (!table.isActive() || table.getStatus() == TableStatus.UNAVAILABLE) {
                throw new BadRequestException("TABLE_UNAVAILABLE", "This table is currently unavailable");
            }
            payload.put("tableId", table.getId());
            payload.put("tableNumber", table.getTableNumber());
            payload.put("section", table.getSection());
        }
        return payload;
    }

    public DineInSession openOrResumeDineInSession(String qrToken) {
        QrCodeRecord qr = qrRepository.findByToken(qrToken)
                .orElseThrow(() -> new BadRequestException("INVALID_QR", "Invalid table QR token"));
        if (!qr.isActive() || !"TABLE".equals(qr.getType())) {
            throw new BadRequestException("INVALID_TABLE_QR", "This QR code is not an active table QR");
        }
        Restaurant r = restaurantRepository.findById(qr.getRestaurantId())
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive() || !r.getOrderingOptions().isDineInAvailable()) {
            throw new BadRequestException("DINE_IN_UNAVAILABLE", "Dine-in ordering is currently unavailable");
        }
        RestaurantTable table = tableRepository.findById(r.getId(), qr.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("Table not found"));
        if (!table.isActive() || table.getStatus() == TableStatus.UNAVAILABLE) {
            throw new BadRequestException("TABLE_UNAVAILABLE", "Table is currently unavailable");
        }

        long now = System.currentTimeMillis();
        Optional<DineInSession> activeSession = sessionRepository.findByRestaurantId(r.getId()).stream()
                .filter(s -> table.getId().equals(s.getTableId()))
                .filter(s -> "ACTIVE".equals(s.getSessionStatus()) || "BILL_REQUESTED".equals(s.getSessionStatus()))
                .filter(s -> s.getExpiresAt() > now)
                .findFirst();

        if (activeSession.isPresent()) {
            return activeSession.get();
        }

        DineInSession session = new DineInSession();
        session.setId(IdGenerator.shortId("din"));
        session.setRestaurantId(r.getId());
        session.setTableId(table.getId());
        session.setTableNumber(table.getTableNumber());
        session.setQrToken(qrToken);
        session.setSessionStatus("ACTIVE");
        session.setOpenedAt(now);
        session.setExpiresAt(now + 4 * 60 * 60 * 1000L);
        sessionRepository.save(session);

        if (table.getStatus() == TableStatus.AVAILABLE) {
            table.setStatus(TableStatus.OCCUPIED);
            tableRepository.save(r.getId(), table);
        }
        return session;
    }

    public DineInSession requestBill(String sessionId) {
        DineInSession session = validateActiveSession(sessionId);
        session.setBillRequested(true);
        session.setSessionStatus("BILL_REQUESTED");
        return sessionRepository.save(session);
    }

    public DineInSession closeSession(AuthenticatedUser user, String restaurantId, String sessionId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        DineInSession session = sessionRepository.findById(sessionId)
                .filter(s -> restaurantId.equals(s.getRestaurantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Dine-in session not found"));
        session.setSessionStatus("CLOSED");
        session.setClosedAt(System.currentTimeMillis());
        sessionRepository.save(session);

        tableRepository.findById(restaurantId, session.getTableId()).ifPresent(table -> {
            table.setStatus(TableStatus.CLEANING);
            tableRepository.save(restaurantId, table);
        });
        return session;
    }

    public DineInSession validateActiveSession(String sessionId) {
        DineInSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new BadRequestException("INVALID_SESSION", "Invalid dine-in session"));
        if ("CLOSED".equals(session.getSessionStatus()) || "EXPIRED".equals(session.getSessionStatus())
                || session.getExpiresAt() < System.currentTimeMillis()) {
            throw new BadRequestException("SESSION_EXPIRED", "This table session has expired or been closed");
        }
        return session;
    }

    public void recordEvent(String restaurantId, String tableId, String qrToken, String eventType, OrderSource source, String orderId) {
        QrAnalyticsEvent ev = new QrAnalyticsEvent();
        ev.setId(IdGenerator.shortId("qev"));
        ev.setRestaurantId(restaurantId);
        ev.setTableId(tableId);
        ev.setQrToken(qrToken);
        ev.setEventType(eventType);
        ev.setSource(source != null ? source : OrderSource.DIRECT);
        ev.setRelatedOrderId(orderId);
        ev.setTimestamp(System.currentTimeMillis());
        qrRepository.saveAnalyticsEvent(ev);
    }

    public Map<String, Object> getQrStats(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.VIEW_REPORTS);
        List<QrCodeRecord> qrs = qrRepository.findByRestaurantId(restaurantId);
        List<QrAnalyticsEvent> events = qrRepository.findAnalyticsByRestaurantId(restaurantId);
        long restaurantScans = events.stream().filter(e -> "RESTAURANT_QR_SCAN".equals(e.getEventType())).count();
        long tableScans = events.stream().filter(e -> "TABLE_QR_SCAN".equals(e.getEventType())).count();
        long pageVisits = events.stream().filter(e -> "PAGE_VISIT".equals(e.getEventType())).count();
        long qrOrdersCreated = events.stream().filter(e -> "QR_ORDER_CREATED".equals(e.getEventType())).count();
        long qrOrdersCompleted = events.stream().filter(e -> "QR_ORDER_COMPLETED".equals(e.getEventType())).count();

        return Map.of(
                "qrCodes", qrs,
                "restaurantScans", restaurantScans,
                "tableScans", tableScans,
                "pageVisits", pageVisits,
                "qrOrdersCreated", qrOrdersCreated,
                "qrOrdersCompleted", qrOrdersCompleted
        );
    }

    public String buildPublicRestaurantUrl(String slug, String tableToken) {
        String base = properties.getFrontendPublicUrl().replaceAll("/+$", "");
        if (tableToken != null && !tableToken.isBlank()) {
            return base + "/public-order.html?slug=" + slug + "&qr=" + tableToken;
        }
        return base + "/public-order.html?slug=" + slug + "&source=restaurant_qr";
    }
}
