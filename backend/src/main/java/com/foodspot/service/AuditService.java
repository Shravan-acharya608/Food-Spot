package com.foodspot.service;

import com.foodspot.model.AuditLog;
import com.foodspot.repository.AuditLogRepository;
import com.foodspot.utility.IdGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void record(String actorUid, String actorEmail, String action, String entityType, String entityId, Map<String, Object> metadata) {
        try {
            AuditLog entry = new AuditLog();
            entry.setId(IdGenerator.shortId("aud"));
            entry.setActorUid(actorUid);
            entry.setActorEmail(actorEmail);
            entry.setAction(action);
            entry.setEntityType(entityType);
            entry.setEntityId(entityId);
            if (metadata != null) {
                entry.setMetadata(metadata);
            }
            entry.setTimestamp(System.currentTimeMillis());
            repository.save(entry);
        } catch (Exception ex) {
            log.warn("Failed to persist audit log for {} {}: {}", action, entityId, ex.getMessage());
        }
    }

    public List<AuditLog> listRecent(int limit) {
        List<AuditLog> all = repository.findAll();
        return all.size() > limit ? all.subList(0, limit) : all;
    }
}
