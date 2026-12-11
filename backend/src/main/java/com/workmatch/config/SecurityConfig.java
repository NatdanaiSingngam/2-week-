/*
 * ==== Workmatch · Backend · ตั้งค่าระบบ ====
 * ไฟล์: backend/src/main/java/com/workmatch/config/SecurityConfig.java
 * หน้าที่: กำหนดว่าหน้าไหนต้องล็อกอิน / บทบาทไหนเข้าได้ (STUDENT, COMPANY, ADMIN) และตั้งค่าหน้า login/logout
 */
package com.workmatch.config;

import com.workmatch.repository.UserRepository;
import com.workmatch.security.ActiveAccountFilter;
import com.workmatch.security.RoleRedirectSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;

/**
 * งาน A2: form login + BCrypt + แยกสิทธิ์ STUDENT / COMPANY
 * CSRF เปิดตามค่าเริ่มต้น (ฟอร์ม Thymeleaf ที่ใช้ th:action ได้ token อัตโนมัติ)
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UserRepository users) throws Exception {
        http
            // บัญชีที่ถูกระงับระหว่างล็อกอินค้างอยู่ ถูกตัดสิทธิ์ที่คำขอถัดไป
            .addFilterBefore(new ActiveAccountFilter(users), AuthorizationFilter.class)
            .authorizeHttpRequests(auth -> auth
                // /error ต้องเปิดไว้ เพื่อให้หน้า error ภาษาไทย (templates/error/403.html, 404.html, error.html) แสดงได้
                // /forgot-password, /reset-password = ลืมรหัสผ่าน (UC-02) เข้าได้โดยไม่ล็อกอิน (CSRF ยังเปิดตามเดิม)
                // "/" = หน้าแรก (Landing Page) เปิดให้ทุกคนดูได้ ถ้า login แล้ว HomeController จะส่งไปหน้าของบทบาทตัวเอง
                .requestMatchers("/", "/login", "/register", "/forgot-password", "/reset-password", "/css/**", "/js/**", "/images/**", "/error").permitAll()
                .requestMatchers("/student/**").hasRole("STUDENT")
                .requestMatchers("/company/**").hasRole("COMPANY")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .usernameParameter("username")      // ช่องอีเมลในฟอร์มชื่อ username
                .passwordParameter("password")
                .successHandler(new RoleRedirectSuccessHandler())
                .failureUrl("/login?error")
                .permitAll())
            // token ในหน้า login เก่าใช้ไม่ได้ (เช่น เซิร์ฟเวอร์รีสตาร์ต): พากลับไปหน้า login ใหม่แทนหน้า 403
            .exceptionHandling(ex -> ex.accessDeniedHandler((request, response, denied) -> {
                String path = request.getRequestURI().substring(request.getContextPath().length());
                if (denied instanceof CsrfException && ("/login".equals(path) || "/logout".equals(path))) {
                    response.sendRedirect(request.getContextPath() + "/login?expired");
                } else {
                    new AccessDeniedHandlerImpl().handle(request, response, denied);
                }
            }))
            .logout(logout -> logout
                .logoutUrl("/logout")               // ต้องเป็น POST พร้อม CSRF token
                .logoutSuccessUrl("/login?logout")
                .permitAll());
        return http.build();
    }
}
