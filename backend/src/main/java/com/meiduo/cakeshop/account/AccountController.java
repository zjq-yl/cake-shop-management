package com.meiduo.cakeshop.account;

import com.meiduo.cakeshop.common.ApiResponse;
import com.meiduo.cakeshop.security.AppUserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AccountController {
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;

    public AccountController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder,
                             AuthenticationManager authenticationManager,
                             SecurityContextRepository securityContextRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    @PostMapping("/auth/register")
    @Transactional
    public ApiResponse<AccountView> register(@Valid @RequestBody RegisterRequest request,
                                             HttpServletRequest servletRequest, HttpServletResponse response) {
        jdbcTemplate.update("""
                INSERT INTO app_user (phone, password_hash, nickname, role, enabled)
                VALUES (?, ?, ?, 'CUSTOMER', 1)
                """, request.phone(), passwordEncoder.encode(request.password()), request.nickname().trim());
        return authenticate(request.phone(), request.password(), servletRequest, response);
    }

    @PostMapping("/auth/login")
    public ApiResponse<AccountView> login(@Valid @RequestBody LoginRequest request,
                                          HttpServletRequest servletRequest, HttpServletResponse response) {
        return authenticate(request.phone(), request.password(), servletRequest, response);
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        return ApiResponse.success(null);
    }

    @GetMapping("/me")
    public ApiResponse<AccountView> me(Authentication authentication) {
        return ApiResponse.success(view((AppUserPrincipal) authentication.getPrincipal()));
    }

    @PatchMapping("/me")
    @Transactional
    public ApiResponse<AccountView> updateProfile(@Valid @RequestBody ProfileRequest request,
                                                  Authentication authentication) {
        var user = (AppUserPrincipal) authentication.getPrincipal();
        jdbcTemplate.update("UPDATE app_user SET nickname = ?, pickup_name = ?, pickup_phone = ? WHERE id = ?",
                request.nickname().trim(), blankToNull(request.pickupName()), blankToNull(request.pickupPhone()), user.id());
        return ApiResponse.success(view(user));
    }

    @PostMapping("/auth/password")
    @Transactional
    public ApiResponse<Void> changePassword(@Valid @RequestBody PasswordRequest request,
                                            Authentication authentication, HttpServletRequest servletRequest) {
        var user = (AppUserPrincipal) authentication.getPrincipal();
        var encodedPassword = jdbcTemplate.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                String.class, user.id());
        if (!passwordEncoder.matches(request.currentPassword(), encodedPassword)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"当前密码不正确");
        }
        jdbcTemplate.update("UPDATE app_user SET password_hash = ?, session_version = session_version + 1 WHERE id = ?",
                passwordEncoder.encode(request.newPassword()), user.id());
        HttpSession session = servletRequest.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return ApiResponse.success(null);
    }

    private ApiResponse<AccountView> authenticate(String phone, String password, HttpServletRequest request,
                                                   HttpServletResponse response) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(phone, password));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        request.getSession(true);
        request.changeSessionId();
        securityContextRepository.saveContext(context, request, response);
        return ApiResponse.success(view((AppUserPrincipal) authentication.getPrincipal()));
    }

    private AccountView view(AppUserPrincipal user) {
        return jdbcTemplate.queryForObject("SELECT id,phone,nickname,role,enabled,pickup_name,pickup_phone FROM app_user WHERE id=?",
                (rs,n)->new AccountView(rs.getLong("id"),rs.getString("phone"),rs.getString("nickname"),rs.getString("role"),rs.getBoolean("enabled"),rs.getString("pickup_name"),rs.getString("pickup_phone")),user.id());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record RegisterRequest(@NotBlank @Pattern(regexp = "^1\\d{10}$", message = "Enter an 11-digit mobile phone number") String phone,
                                  @NotBlank @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters") String password,
                                  @NotBlank @Size(max = 40) String nickname) { }
    public record LoginRequest(@NotBlank @Pattern(regexp = "^1\\d{10}$", message = "Enter an 11-digit mobile phone number") String phone,
                               @NotBlank String password) { }
    public record ProfileRequest(@NotBlank @Size(max = 40) String nickname,
                                @Size(max = 40) String pickupName,
                                @Pattern(regexp = "^$|^1\\d{10}$", message = "Enter an 11-digit mobile phone number") String pickupPhone) { }
    public record PasswordRequest(@NotBlank String currentPassword,
                                  @NotBlank @Size(min = 8, max = 72) String newPassword) { }
    public record AccountView(long id, String phone, String nickname, String role, boolean enabled, String pickupName, String pickupPhone) { }
}
