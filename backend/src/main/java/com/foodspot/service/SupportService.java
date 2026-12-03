package com.foodspot.service;

import com.foodspot.dto.SupportTicketCreateRequest;
import com.foodspot.dto.SupportTicketReplyRequest;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.StaffPermission;
import com.foodspot.model.SupportTicket;
import com.foodspot.model.TicketStatus;
import com.foodspot.repository.SupportTicketRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SupportService {

    private final SupportTicketRepository ticketRepository;
    private final PermissionGuard permissionGuard;
    private final NotificationService notificationService;

    public SupportService(
            SupportTicketRepository ticketRepository,
            PermissionGuard permissionGuard,
            NotificationService notificationService) {
        this.ticketRepository = ticketRepository;
        this.permissionGuard = permissionGuard;
        this.notificationService = notificationService;
    }

    public SupportTicket createTicket(AuthenticatedUser user, SupportTicketCreateRequest req) {
        long now = System.currentTimeMillis();
        SupportTicket ticket = new SupportTicket();
        ticket.setId(IdGenerator.shortId("tkt"));
        ticket.setCreatedByUid(user.getUid());
        ticket.setCreatedByName(user.getFullName());
        ticket.setRestaurantId(req.getRestaurantId());
        ticket.setOrderId(req.getOrderId());
        ticket.setCategory(req.getCategory().trim());
        ticket.setSubject(req.getSubject().trim());
        ticket.setDescription(req.getDescription().trim());
        ticket.setStatus(TicketStatus.OPEN);
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);
        return ticketRepository.save(ticket);
    }

    public List<SupportTicket> listMyTickets(String uid) {
        return ticketRepository.findByCreatedByUid(uid);
    }

    public List<SupportTicket> listRestaurantTickets(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_SUPPORT);
        return ticketRepository.findByRestaurantId(restaurantId);
    }

    public List<SupportTicket> listAllTickets(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return ticketRepository.findAll();
    }

    public SupportTicket replyToTicket(AuthenticatedUser user, String ticketId, SupportTicketReplyRequest req) {
        SupportTicket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Support ticket not found"));

        boolean isCreator = user.getUid().equals(ticket.getCreatedByUid());
        boolean isRestaurantStaff = ticket.getRestaurantId() != null
                && permissionGuard.hasRestaurantAccess(user, ticket.getRestaurantId(), StaffPermission.MANAGE_SUPPORT);

        if (!isCreator && !isRestaurantStaff && !user.isAdmin()) {
            throw new ForbiddenException("Access denied to support ticket");
        }

        SupportTicket.TicketMessage msg = new SupportTicket.TicketMessage();
        msg.setId(IdGenerator.shortId("tmsg"));
        msg.setSenderUid(user.getUid());
        msg.setSenderName(user.getFullName());
        msg.setSenderRole(user.isAdmin() ? "PLATFORM_ADMIN" : (isRestaurantStaff ? "RESTAURANT_STAFF" : "CUSTOMER"));
        msg.setMessage(req.getMessage().trim());
        msg.setCreatedAt(System.currentTimeMillis());
        ticket.getMessages().add(msg);

        if (req.getStatus() != null && (user.isAdmin() || isRestaurantStaff || req.getStatus() == TicketStatus.CLOSED)) {
            ticket.setStatus(req.getStatus());
        } else if (isRestaurantStaff || user.isAdmin()) {
            ticket.setStatus(TicketStatus.WAITING_FOR_CUSTOMER);
        }
        ticket.setUpdatedAt(System.currentTimeMillis());
        ticketRepository.save(ticket);

        if (!isCreator) {
            notificationService.notifyUser(ticket.getCreatedByUid(),
                    "Support Update: " + ticket.getSubject(),
                    req.getMessage().trim(), "SUPPORT_REPLY", ticket.getId());
        }
        return ticket;
    }
}
