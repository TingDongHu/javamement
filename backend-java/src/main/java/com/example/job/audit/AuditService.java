package com.example.job.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(
            String tenantId,
            String actor,
            String action,
            String resourceType,
            String resourceId,
            Map<String, Object> detail) {
        AuditLog log = new AuditLog();
        log.setTenantId(tenantId);
        log.setActor(actor);
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        try {
            log.setDetailJson(objectMapper.writeValueAsString(detail));
        } catch (JsonProcessingException e) {
            log.setDetailJson("{\"error\":\"serialization_failed\"}");
        }
        auditLogRepository.save(log);
    }
}
