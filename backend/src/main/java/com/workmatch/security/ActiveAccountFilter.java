/*
 * ==== Workmatch · Backend · ความปลอดภัย / ล็อกอิน ====
 * ไฟล์: backend/src/main/java/com/workmatch/security/ActiveAccountFilter.java
 * หน้าที่: บัญชีที่ถูกระงับ (หรือไม่มีแล้ว) ใช้งานต่อไม่ได้ทันที แม้ล็อกอินค้างอยู่
 * เรียกใช้: UserRepository
 * ถูกเรียกโดย: SecurityConfig
 */
package com.workmatch.security;

import com.workmatch.entity.User;
import com.workmatch.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Spring Security ตรวจ enabled เฉพาะตอนล็อกอิน ตัวกรองนี้ตรวจซ้ำทุกคำขอ ถ้าถูกระงับให้จบ session แล้วพาไปหน้า login
 * ไม่ใส่ @Component เพื่อไม่ให้ Spring Boot ลงทะเบียนซ้ำนอกสายของ Spring Security
 */
public class ActiveAccountFilter extends OncePerRequestFilter {

    private final UserRepository users;

    public ActiveAccountFilter(UserRepository users) {
        this.users = users;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/css/") || path.startsWith("/js/") || path.startsWith("/images/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
                && !users.findByEmail(auth.getName()).map(User::isEnabled).orElse(false)) {
            new SecurityContextLogoutHandler().logout(request, response, auth);
            response.sendRedirect(request.getContextPath() + "/login?suspended");
            return;
        }
        chain.doFilter(request, response);
    }
}
