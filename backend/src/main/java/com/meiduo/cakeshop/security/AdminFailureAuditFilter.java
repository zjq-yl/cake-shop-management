package com.meiduo.cakeshop.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meiduo.cakeshop.common.AdminAuditService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.security.core.context.SecurityContextHolder;
import java.io.IOException;

/** Records failed admin mutations without storing request bodies or credentials. */
public class AdminFailureAuditFilter extends OncePerRequestFilter {
    private final AdminAuditService audit;
    private final ObjectMapper mapper;
    public AdminFailureAuditFilter(AdminAuditService audit,ObjectMapper mapper){this.audit=audit;this.mapper=mapper;}
    @Override protected boolean shouldNotFilter(HttpServletRequest request){return !request.getRequestURI().startsWith("/api/admin/")||java.util.Set.of("GET","HEAD","OPTIONS").contains(request.getMethod());}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth==null||!(auth.getPrincipal() instanceof AppUserPrincipal actor)||!actor.role().equals("ADMIN")){chain.doFilter(request,response);return;}
        var wrapped=new ContentCachingResponseWrapper(response);
        try{
            chain.doFilter(request,wrapped);
            if(wrapped.getStatus()>=400){
                String reason="HTTP "+wrapped.getStatus();
                try{reason=mapper.readTree(wrapped.getContentAsByteArray()).path("message").asText(reason);}catch(IOException ignored){}
                String[] parts=request.getRequestURI().split("/");String module=parts.length>3?parts[3]:"admin";
                Long target=null;if(parts.length>4&&parts[4].matches("[0-9]{1,18}"))target=Long.valueOf(parts[4]);
                audit.failure(actor,module,request.getMethod(),target,reason);
            }
        }finally{wrapped.copyBodyToResponse();}
    }
}
