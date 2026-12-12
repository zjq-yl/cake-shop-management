package com.meiduo.cakeshop.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AdminAuditService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public AdminAuditService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public void record(AppUserPrincipal actor, String module, String action, Long targetId, Object before, Object after) {
        record(actor, module, action, targetId, before, after, null);
    }

    public void record(AppUserPrincipal actor, String module, String action, Long targetId, Object before, Object after, String reason) {
        jdbc.update("""
                INSERT INTO admin_log (actor_id, module, action, target_id, before_data, after_data, result, reason)
                VALUES (?, ?, ?, ?, CAST(? AS JSON), CAST(? AS JSON), 'SUCCESS', ?)
                """, actor.id(), module, action, targetId, json(before), json(after), reason);
    }

    private String json(Object value) {
        if (value == null) return null;
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("Could not serialize audit record", exception); }
    }

    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void failure(AppUserPrincipal actor,String module,String action,Long target,String reason){
        jdbc.update("INSERT INTO admin_log(actor_id,module,action,target_id,result,reason) VALUES(?,?,?,?,'FAILED',?)",
                actor.id(),module,action,target,reason.substring(0,Math.min(200,reason.length())));
    }
}
