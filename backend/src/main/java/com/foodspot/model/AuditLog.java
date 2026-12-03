package com.foodspot.model;

import java.util.HashMap;
import java.util.Map;

public class AuditLog {
    private String id;
    private String actorUid;
    private String actorEmail;
    private String action;
    private String entityType;
    private String entityId;
    private Map<String, Object> metadata = new HashMap<>();
    private long timestamp;

    public AuditLog() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getActorUid() { return actorUid; }
    public void setActorUid(String actorUid) { this.actorUid = actorUid; }
    public String getActorEmail() { return actorEmail; }
    public void setActorEmail(String actorEmail) { this.actorEmail = actorEmail; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String entityId) { this.entityId = entityId; }
    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata != null ? metadata : new HashMap<>(); }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
