package com.meiduo.cakeshop.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(org.springframework.security.web.csrf.CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> {
                            response.setStatus(401); response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"code\":\"UNAUTHENTICATED\",\"message\":\"请先登录\",\"data\":null}");
                        })
                        .accessDeniedHandler((request, response, error) -> {
                            response.setStatus(403); response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"code\":\"FORBIDDEN\",\"message\":\"没有操作权限\",\"data\":null}");
                        }))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/health", "/api/csrf", "/actuator/health", "/api/auth/login", "/api/auth/register", "/api/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/cakes", "/api/cakes/**", "/api/categories", "/api/notices", "/api/notices/**", "/api/slots").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/staff/**").hasRole("STAFF")
                        .requestMatchers("/api/orders", "/api/orders/**").hasRole("CUSTOMER")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .addFilterBefore(new SessionValidityFilter(userDetailsService), UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new AdminFailureAuditFilter(audit,mapper), UsernamePasswordAuthenticationFilter.class)
                .securityContext(context -> context.securityContextRepository(securityContextRepository()))
                .build();
    }

    private final AppUserDetailsService userDetailsService;
    private final com.meiduo.cakeshop.common.AdminAuditService audit;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public SecurityConfig(AppUserDetailsService userDetailsService,com.meiduo.cakeshop.common.AdminAuditService audit,com.fasterxml.jackson.databind.ObjectMapper mapper) {
        this.userDetailsService = userDetailsService;
        this.audit=audit;this.mapper=mapper;
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }
}
