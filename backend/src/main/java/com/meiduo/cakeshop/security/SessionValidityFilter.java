package com.meiduo.cakeshop.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class SessionValidityFilter extends OncePerRequestFilter {
    private final AppUserDetailsService users;

    public SessionValidityFilter(AppUserDetailsService users) {
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AppUserPrincipal previous) {
            try {
                var current = (AppUserPrincipal) users.loadUserByUsername(previous.phone());
                if (!current.enabled() || current.sessionVersion() != previous.sessionVersion()) {
                    SecurityContextHolder.clearContext();
                    var session = request.getSession(false);
                    if (session != null) session.invalidate();
                } else {
                    var refreshed = SecurityContextHolder.createEmptyContext();
                    refreshed.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                            current, authentication.getCredentials(), current.getAuthorities()));
                    SecurityContextHolder.setContext(refreshed);
                }
            } catch (UsernameNotFoundException exception) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
            }
        }
        chain.doFilter(request, response);
    }
}
