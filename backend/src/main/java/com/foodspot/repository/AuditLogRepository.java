package com.foodspot.repository;

import com.foodspot.model.AuditLog;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;

@Repository
public class AuditLogRepository {

    public static final String COLLECTION = "auditLogs";

    private final FirestoreRepositorySupport support;

    public AuditLogRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public AuditLog save(AuditLog log) {
        support.setDoc(COLLECTION, log.getId(), log);
        return log;
    }

    public List<AuditLog> findAll() {
        List<AuditLog> list = support.getAll(COLLECTION, AuditLog.class);
        list.sort(Comparator.comparingLong(AuditLog::getTimestamp).reversed());
        return list;
    }
}
