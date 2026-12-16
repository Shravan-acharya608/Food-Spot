package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.qr.QrCodeGenerator;
import com.foodspot.repository.DineInSessionRepository;
import com.foodspot.repository.QrRepository;
import com.foodspot.repository.ReservationRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.TableRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.IdGenerator;
import org.springframework.beans.factory.annotation.Autowired;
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
    private ReservationRepository reservationRepository;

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

    @Autowired(required = false)
    public void setReservationRepository(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    public QrCodeRecord generateOrRegenerateRestaurantQr(AuthenticatedUser user, String restaurantId, boolean regenerate) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        List<QrCodeRecord> existing = qrRepository.findByRestaurantId(restaurantId).stream()
                .filter(q -> "RESTAURANT".equals(q.getType()))
                .toList();

        if (!regenerate) {
            Optional<QrCodeRecord> active = existing.stream().filter(QrCodeRecord::isActive).findFirst();
            if (active.isPresent()) {
                QrCodeRecord rec = active.get();
                if (rec.getTargetUrl() == null || !rec.getTargetUrl().contains("qr=")) {
                    rec.setTargetUrl(buildPublicRestaurantUrl(r.getSlug(), rec.getToken(), false));
                    rec.setUpdatedAt(System.currentTimeMillis());
                    return qrRepository.saveQr(rec);
                }
                return rec;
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
        qr.setTargetUrl(buildPublicRestaurantUrl(r.getSlug(), token, false));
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

    public String getPublicCommonQrToken(String restaurantId) {
        if (restaurantId == null || restaurantId.isBlank()) return null;
        return qrRepository.findByRestaurantId(restaurantId).stream()
                .filter(q -> "RESTAURANT".equals(q.getType()) && q.isActive())
                .map(QrCodeRecord::getToken)
                .findFirst()
                .orElse(null);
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
        qr.setTargetUrl(buildPublicRestaurantUrl(r.getSlug(), token, true));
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
        String label = "TABLE".equals(qr.getType())
                ? "Table " + qr.getTableNumber()
                : "Table Menu & Ordering QR • Write Table No. Below: [ Table ____ ]";
        return qrCodeGenerator.generatePrintablePdf(r.getName(), label, qr.getTargetUrl());
    }

    public Map<String, Object> getWebsiteQrDetails(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        String websiteUrl = buildWebsiteGoogleUrl(r.getSlug());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("restaurantId", r.getId());
        out.put("restaurantName", r.getName());
        out.put("restaurantSlug", r.getSlug());
        out.put("websiteUrl", websiteUrl);
        out.put("publicOrderUrl", websiteUrl);
        return out;
    }

    public byte[] renderWebsiteQrPng(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        return qrCodeGenerator.generatePng(buildWebsiteGoogleUrl(r.getSlug()), 420);
    }

    public byte[] renderWebsiteQrPdf(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_QR);
        String url = buildWebsiteGoogleUrl(r.getSlug());
        return qrCodeGenerator.generatePrintablePdf(
                r.getName(),
                "Official Website & Google Profile QR • Scan for Menu & En-Route Pre-Order",
                url);
    }

    public String buildWebsiteGoogleUrl(String slug) {
        String base = properties.getFrontendPublicUrl().replaceAll("/+$", "");
        return base + "/restaurant-details.html?slug=" + slug + "&source=google_qr";
    }

    public List<Map<String, Object>> listPublicTables(String restaurantId) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive()) {
            throw new ResourceNotFoundException("Restaurant not available");
        }
        long now = System.currentTimeMillis();
        Set<String> activeSessionTableIds = new HashSet<>();
        for (DineInSession s : sessionRepository.findByRestaurantId(restaurantId)) {
            if (("ACTIVE".equals(s.getSessionStatus()) || "BILL_REQUESTED".equals(s.getSessionStatus()))
                    && s.getExpiresAt() > now && s.getTableId() != null) {
                activeSessionTableIds.add(s.getTableId());
            }
        }
        return tableRepository.findByRestaurantId(restaurantId).stream()
                .filter(RestaurantTable::isActive)
                .sorted(Comparator.comparing(RestaurantTable::getTableNumber))
                .map(t -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", t.getId());
                    item.put("tableNumber", t.getTableNumber());
                    item.put("capacity", t.getCapacity());
                    item.put("section", t.getSection());
                    item.put("status", t.getStatus());
                    item.put("active", t.isActive());
                    item.put("hasActiveSession", activeSessionTableIds.contains(t.getId()));
                    return item;
                })
                .toList();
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
        payload.put("requiresManualTableSelection", !"TABLE".equals(qr.getType()));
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
        DineInSessionRequest req = new DineInSessionRequest();
        req.setQrToken(qrToken);
        return openOrResumeDineInSession(req, null);
    }

    public DineInSession openOrResumeDineInSession(DineInSessionRequest req, AuthenticatedUser optionalUser) {
        QrCodeRecord qr = null;
        String resolvedRestaurantId = req.getRestaurantId();
        String resolvedTableId = req.getTableId();
        String resolvedTableNumber = req.getTableNumber();

        if (req.getQrToken() != null && !req.getQrToken().isBlank()) {
            qr = qrRepository.findByToken(req.getQrToken().trim())
                    .orElseThrow(() -> new BadRequestException("INVALID_QR", "Invalid QR token"));
            if (!qr.isActive()) {
                throw new BadRequestException("QR_DISABLED", "This QR ordering link has been deactivated");
            }
            if (resolvedRestaurantId != null && !resolvedRestaurantId.isBlank()
                    && !resolvedRestaurantId.equals(qr.getRestaurantId())) {
                throw new BadRequestException("QR_RESTAURANT_MISMATCH", "QR code does not match this restaurant");
            }
            resolvedRestaurantId = qr.getRestaurantId();
            if ("TABLE".equals(qr.getType())) {
                resolvedTableId = qr.getTableId();
            }
        }

        if (resolvedRestaurantId == null || resolvedRestaurantId.isBlank()) {
            throw new BadRequestException("RESTAURANT_REQUIRED", "Restaurant identifier or valid QR code is required");
        }

        Restaurant r = restaurantRepository.findById(resolvedRestaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED || !r.isActive() || !r.getOrderingOptions().isDineInAvailable()) {
            throw new BadRequestException("DINE_IN_UNAVAILABLE", "Dine-in ordering is currently unavailable");
        }

        RestaurantTable table = resolveTableForRestaurant(r.getId(), resolvedTableId, resolvedTableNumber);
        if (!table.isActive() || table.getStatus() == TableStatus.UNAVAILABLE || table.getStatus() == TableStatus.CLEANING) {
            throw new BadRequestException("TABLE_UNAVAILABLE", "Table " + table.getTableNumber() + " is currently unavailable");
        }

        if (table.getStatus() == TableStatus.RESERVED) {
            validateReservedTableAssignment(r.getId(), table, req.getReservationId(), optionalUser);
        }

        long now = System.currentTimeMillis();
        Optional<DineInSession> activeSessionOpt = sessionRepository.findByRestaurantId(r.getId()).stream()
                .filter(s -> table.getId().equals(s.getTableId()))
                .filter(s -> "ACTIVE".equals(s.getSessionStatus()) || "BILL_REQUESTED".equals(s.getSessionStatus()))
                .filter(s -> s.getExpiresAt() > now)
                .findFirst();

        if (activeSessionOpt.isPresent()) {
            DineInSession existing = activeSessionOpt.get();
            if (isCallerAuthorizedForSession(existing, req.getSessionToken(), optionalUser, r.getId())) {
                return existing;
            }
            throw new ConflictException("TABLE_OCCUPIED",
                    "Table " + table.getTableNumber() + " currently has an active dining session. "
                            + "Please verify your table number or ask restaurant staff to assist.");
        }

        DineInSession session = new DineInSession();
        session.setId(IdGenerator.shortId("din"));
        session.setRestaurantId(r.getId());
        session.setTableId(table.getId());
        session.setTableNumber(table.getTableNumber());
        session.setQrToken(qr != null ? qr.getToken() : null);
        session.setCustomerUid(optionalUser != null ? optionalUser.getUid() : null);
        session.setSessionSecret(IdGenerator.secureToken(24));
        session.setSessionCode(IdGenerator.numericOtp(4));
        session.setReservationId(req.getReservationId());
        session.setSessionStatus("ACTIVE");
        session.setOpenedAt(now);
        session.setExpiresAt(now + 4 * 60 * 60 * 1000L);
        sessionRepository.save(session);

        if (table.getStatus() == TableStatus.AVAILABLE || table.getStatus() == TableStatus.RESERVED) {
            table.setStatus(TableStatus.OCCUPIED);
            tableRepository.save(r.getId(), table);
        }
        return session;
    }

    public DineInSession requestBill(String sessionId) {
        return requestBill(sessionId, null, null);
    }

    public DineInSession requestBill(String sessionId, String sessionToken, AuthenticatedUser optionalUser) {
        DineInSession session = validateActiveSession(sessionId);
        verifySessionCaller(session, sessionToken, optionalUser);
        session.setBillRequested(true);
        session.setSessionStatus("BILL_REQUESTED");
        return sessionRepository.save(session);
    }

    public void verifySessionCaller(DineInSession session, String sessionToken, AuthenticatedUser optionalUser) {
        if (!isCallerAuthorizedForSession(session, sessionToken, optionalUser, session.getRestaurantId())) {
            throw new ForbiddenException("You are not authorized to access this table's dining session");
        }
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
            table.setStatus(TableStatus.AVAILABLE);
            tableRepository.save(restaurantId, table);
        });
        return session;
    }

    public List<DineInSession> listActiveSessions(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_TABLES);
        long now = System.currentTimeMillis();
        return sessionRepository.findByRestaurantId(restaurantId).stream()
                .filter(s -> ("ACTIVE".equals(s.getSessionStatus()) || "BILL_REQUESTED".equals(s.getSessionStatus()))
                        && s.getExpiresAt() > now)
                .sorted(Comparator.comparingLong(DineInSession::getOpenedAt).reversed())
                .toList();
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
        return buildPublicRestaurantUrl(slug, tableToken, tableToken != null && !tableToken.isBlank());
    }

    public String buildPublicRestaurantUrl(String slug, String token, boolean isTableQr) {
        String base = properties.getFrontendPublicUrl().replaceAll("/+$", "");
        return base + "/public-order.html?slug=" + slug + "&qr=" + token;
    }

    private RestaurantTable resolveTableForRestaurant(String restaurantId, String tableId, String tableNumber) {
        if (tableId != null && !tableId.isBlank()) {
            return tableRepository.findById(restaurantId, tableId.trim())
                    .orElseThrow(() -> new BadRequestException("INVALID_TABLE", "Selected table was not found for this restaurant"));
        }
        if (tableNumber != null && !tableNumber.isBlank()) {
            String normalized = tableNumber.trim().replaceFirst("(?i)^table\\s*", "");
            List<RestaurantTable> existingTables = tableRepository.findByRestaurantId(restaurantId);
            Optional<RestaurantTable> matched = existingTables.stream()
                    .filter(t -> t.getTableNumber().equalsIgnoreCase(tableNumber.trim())
                            || t.getTableNumber().replaceFirst("(?i)^T0*", "").equalsIgnoreCase(normalized.replaceFirst("^0+", "")))
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
            if (existingTables.isEmpty() && normalized.matches("^[A-Za-z0-9 -]{1,16}$")) {
                RestaurantTable dynamicTable = new RestaurantTable();
                dynamicTable.setId("tbl_" + normalized.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"));
                dynamicTable.setRestaurantId(restaurantId);
                dynamicTable.setTableNumber(normalized);
                dynamicTable.setSection("Main");
                dynamicTable.setCapacity(4);
                dynamicTable.setStatus(TableStatus.AVAILABLE);
                return tableRepository.save(restaurantId, dynamicTable);
            }
            throw new BadRequestException("INVALID_TABLE", "Table " + tableNumber + " was not found at this restaurant");
        }
        throw new BadRequestException("TABLE_REQUIRED", "Please select your table number before starting a dine-in session");
    }

    private void validateReservedTableAssignment(String restaurantId, RestaurantTable table, String reservationId, AuthenticatedUser optionalUser) {
        if (optionalUser != null && permissionGuard.hasRestaurantAccess(optionalUser, restaurantId, StaffPermission.MANAGE_TABLES)) {
            return;
        }
        if (reservationRepository == null) {
            return;
        }
        if (reservationId != null && !reservationId.isBlank()) {
            Optional<Reservation> resOpt = reservationRepository.findById(reservationId.trim());
            if (resOpt.isPresent()) {
                Reservation res = resOpt.get();
                boolean matchesRestaurant = restaurantId.equals(res.getRestaurantId());
                boolean matchesOwner = optionalUser != null && optionalUser.getUid().equals(res.getCustomerUid());
                boolean activeBooking = res.getStatus() == ReservationStatus.CONFIRMED || res.getStatus() == ReservationStatus.CHECKED_IN;
                if (matchesRestaurant && matchesOwner && activeBooking) {
                    return;
                }
            }
        }
        if (optionalUser != null) {
            boolean hasMatchingRes = reservationRepository.findByCustomerUid(optionalUser.getUid()).stream()
                    .anyMatch(res -> restaurantId.equals(res.getRestaurantId())
                            && table.getId().equals(res.getTableId())
                            && (res.getStatus() == ReservationStatus.CONFIRMED || res.getStatus() == ReservationStatus.CHECKED_IN));
            if (hasMatchingRes) {
                return;
            }
        }
        throw new ConflictException("TABLE_RESERVED",
                "Table " + table.getTableNumber() + " is currently reserved. Please choose another available table or link your reservation.");
    }

    private boolean isCallerAuthorizedForSession(DineInSession session, String sessionToken, AuthenticatedUser optionalUser, String restaurantId) {
        if (optionalUser != null) {
            if (optionalUser.isAdmin() || permissionGuard.hasRestaurantAccess(optionalUser, restaurantId, StaffPermission.MANAGE_TABLES)
                    || permissionGuard.hasRestaurantAccess(optionalUser, restaurantId, StaffPermission.MANAGE_ORDERS)) {
                return true;
            }
            if (session.getCustomerUid() != null && session.getCustomerUid().equals(optionalUser.getUid())) {
                return true;
            }
        }
        if (session.getSessionSecret() != null && sessionToken != null && !sessionToken.isBlank()) {
            return CryptoUtils.constantTimeEquals(session.getSessionSecret(), sessionToken.trim());
        }
        // Legacy sessions without owner/secret remain usable for backwards compatibility
        return session.getCustomerUid() == null && session.getSessionSecret() == null;
    }
}
