package com.meiduo.cakeshop.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AppUserDetailsService implements UserDetailsService {
    private final JdbcTemplate jdbcTemplate;

    public AppUserDetailsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public UserDetails loadUserByUsername(String phone) throws UsernameNotFoundException {
        return jdbcTemplate.query("""
                SELECT id, phone, password_hash, nickname, role, session_version, enabled
                FROM app_user WHERE phone = ?
                """, (rs, rowNum) -> new AppUserPrincipal(
                rs.getLong("id"), rs.getString("phone"), rs.getString("password_hash"),
                rs.getString("nickname"), rs.getString("role"), rs.getInt("session_version"),
                rs.getBoolean("enabled")), phone)
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }
}
