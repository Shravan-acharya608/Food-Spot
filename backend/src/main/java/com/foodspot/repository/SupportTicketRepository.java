package com.foodspot.repository;

import com.foodspot.model.SupportTicket;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class SupportTicketRepository {

    public static final String COLLECTION = "supportTickets";

    private final FirestoreRepositorySupport support;

    public SupportTicketRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public SupportTicket save(SupportTicket ticket) {
        support.setDoc(COLLECTION, ticket.getId(), ticket);
        return ticket;
    }

    public Optional<SupportTicket> findById(String ticketId) {
        return support.getById(COLLECTION, ticketId, SupportTicket.class);
    }

    public List<SupportTicket> findByCreatedByUid(String uid) {
        List<SupportTicket> list = support.getWhereEqual(COLLECTION, "createdByUid", uid, SupportTicket.class);
        list.sort(Comparator.comparingLong(SupportTicket::getCreatedAt).reversed());
        return list;
    }

    public List<SupportTicket> findByRestaurantId(String restaurantId) {
        List<SupportTicket> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, SupportTicket.class);
        list.sort(Comparator.comparingLong(SupportTicket::getCreatedAt).reversed());
        return list;
    }

    public List<SupportTicket> findAll() {
        List<SupportTicket> list = support.getAll(COLLECTION, SupportTicket.class);
        list.sort(Comparator.comparingLong(SupportTicket::getCreatedAt).reversed());
        return list;
    }
}
