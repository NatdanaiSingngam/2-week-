/*
 * ==== Workmatch · Backend · ความปลอดภัย / ล็อกอิน ====
 * ไฟล์: backend/src/main/java/com/workmatch/security/CustomUserDetailsService.java
 * หน้าที่: โหลดผู้ใช้จากอีเมลตอนล็อกอิน แล้วกำหนดสิทธิ์ตามบทบาท (ระงับบัญชีแล้วเข้าไม่ได้)
 * เรียกใช้: UserRepository
 */
package com.workmatch.security;

import com.workmatch.entity.User;
import com.workmatch.repository.UserRepository;
import com.workmatch.service.EmailNormalizer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/** โหลดผู้ใช้จากอีเมล แล้วให้สิทธิ์ ROLE_STUDENT หรือ ROLE_COMPANY ตามคอลัมน์ role */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository users;

    public CustomUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        // ล้างอักขระซ่อน/NBSP แบบเดียวกับตอนสมัคร (ข้อมูลเดิมในฐานข้อมูลไม่ถูกแก้)
        String normalized = EmailNormalizer.clean(email).toLowerCase(Locale.ROOT);
        if (!EmailNormalizer.isValid(normalized)) throw new UsernameNotFoundException("ไม่พบผู้ใช้");
        User user = users.findByEmail(normalized)
                .orElseThrow(() -> new UsernameNotFoundException("ไม่พบผู้ใช้"));
        // บัญชีที่ผู้ดูแลระบบระงับ (enabled = false) เข้าสู่ระบบไม่ได้
        return new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPasswordHash(),
                user.isEnabled(), true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
    }
}
