package com.meiduo.cakeshop.account;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class InitialAdminProvisioner implements ApplicationRunner {
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final String phone;
    private final String password;

    public InitialAdminProvisioner(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder,
                                   @Value("${app.bootstrap.admin-phone:}") String phone,
                                   @Value("${app.bootstrap.admin-password:}") String password) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.phone = phone;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (phone.isBlank() || password.isBlank()) return;
        if (!phone.matches("^1\\d{10}$") || password.length() < 12) {
            throw new IllegalStateException("Initial admin requires an 11-digit phone and a password of at least 12 characters");
        }
        Integer existing = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone = ?", Integer.class, phone);
        if (existing != null && existing > 0) return;
        jdbcTemplate.update("""
                INSERT INTO app_user (phone, password_hash, nickname, role, enabled)
                VALUES (?, ?, '系统管理员', 'ADMIN', 1)
                """, phone, passwordEncoder.encode(password));
    }
}
