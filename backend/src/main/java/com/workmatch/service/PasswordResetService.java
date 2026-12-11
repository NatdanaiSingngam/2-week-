/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/PasswordResetService.java
 * หน้าที่: ลืมรหัสผ่าน (UC-02): สร้างโทเค็น ส่งลิงก์ ตรวจโทเค็น และตั้งรหัสผ่านใหม่
 * กติกา: โทเค็น SecureRandom 32 ไบต์ (base64url) เก็บเฉพาะ SHA-256, อายุ 30 นาที, ใช้ได้ครั้งเดียว,
 *        คำขอใหม่ยกเลิกโทเค็นเก่า, ไม่เกิน 3 คำขอต่อชั่วโมงต่ออีเมล, บัญชีถูกระงับไม่ได้โทเค็น
 *        ทุกกรณีของคำขอ หน้าเว็บตอบข้อความเดียวกัน (ไม่บอกว่าอีเมลมีบัญชีหรือไม่)
 * เรียกใช้: UserRepository, PasswordResetTokenRepository, PasswordResetMailer, PasswordEncoder
 * ถูกเรียกโดย: PasswordResetController
 */
package com.workmatch.service;

import com.workmatch.entity.PasswordResetToken;
import com.workmatch.entity.User;
import com.workmatch.repository.PasswordResetTokenRepository;
import com.workmatch.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class PasswordResetService {

    public static final int TOKEN_TTL_MINUTES = 30;
    public static final int MAX_REQUESTS_PER_HOUR = 3;
    public static final String INVALID_LINK = "ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว กรุณาขอลิงก์ใหม่";

    private static final int TOKEN_BYTES = 32;
    // base64url ไม่มี padding ของ 32 ไบต์ = 43 ตัวอักษร
    private static final Pattern TOKEN_FORMAT = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final SecureRandom random = new SecureRandom();
    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordResetMailer mailer;
    private final PasswordEncoder passwordEncoder;

    public PasswordResetService(UserRepository users, PasswordResetTokenRepository tokens,
                                PasswordResetMailer mailer, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.tokens = tokens;
        this.mailer = mailer;
        this.passwordEncoder = passwordEncoder;
    }

    /** demoLink ไม่ว่างเฉพาะโหมดสาธิตและเมื่อสร้างโทเค็นจริง */
    public record RequestResult(String demoLink) {}

    /**
     * ขอลิงก์รีเซ็ต: ทำขั้นตอนเหมือนกันทุกกรณี (สร้างโทเค็น + hash + นับคำขอ) เพื่อไม่ให้เวลาตอบต่างกันชัดเจน
     * การส่งอีเมลจริงทำเบื้องหลัง (SmtpPasswordResetMailer) จึงไม่ทำให้เวลาตอบต่างกัน
     */
    @Transactional
    public RequestResult requestReset(String email, String resetBaseUrl) {
        String mail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String rawToken = newRawToken();
        String hash = sha256(rawToken);
        LocalDateTime now = LocalDateTime.now();

        Optional<User> found = mail.isEmpty() || mail.length() > 255 ? Optional.empty() : users.findByEmail(mail);
        long recent = tokens.countByUser_IdAndCreatedAtAfter(found.map(User::getId).orElse(-1L), now.minusHours(1));

        if (found.isEmpty() || !found.get().isEnabled() || recent >= MAX_REQUESTS_PER_HOUR) {
            return new RequestResult(null);
        }
        User user = found.get();
        tokens.invalidateAllForUser(user.getId(), now);
        PasswordResetToken t = new PasswordResetToken();
        t.setUser(user);
        t.setTokenHash(hash);
        t.setCreatedAt(now);
        t.setExpiresAt(now.plusMinutes(TOKEN_TTL_MINUTES));
        tokens.save(t);

        String link = resetBaseUrl + "?token=" + rawToken;
        try {
            mailer.send(user.getEmail(), link);
        } catch (RuntimeException ignored) {
            // หน้าเว็บต้องตอบข้อความเดิมเสมอ
        }
        return new RequestResult(mailer.showsLinkOnPage() ? link : null);
    }

    /** โทเค็นยังใช้ได้หรือไม่ (ใช้ตอนเปิดหน้า /reset-password) */
    @Transactional(readOnly = true)
    public boolean isValid(String rawToken) {
        return findValid(rawToken).isPresent();
    }

    /** ตั้งรหัสผ่านใหม่ ไม่ผ่านโยน IllegalArgumentException พร้อมข้อความภาษาไทย */
    @Transactional
    public void resetPassword(String rawToken, String password, String confirmPassword) {
        PasswordResetToken t = findValid(rawToken).orElseThrow(() -> new IllegalArgumentException(INVALID_LINK));
        if (password == null || password.length() < RegistrationService.MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "รหัสผ่านต้องยาวอย่างน้อย " + RegistrationService.MIN_PASSWORD_LENGTH + " ตัวอักษร");
        }
        if (!password.equals(confirmPassword)) {
            throw new IllegalArgumentException("รหัสผ่านและยืนยันรหัสผ่านไม่ตรงกัน");
        }
        User user = t.getUser();
        Long userId = user.getId();
        LocalDateTime now = LocalDateTime.now();
        if (tokens.markUsed(t.getId(), now) != 1) {
            throw new IllegalArgumentException(INVALID_LINK);
        }
        User fresh = users.findById(userId).orElseThrow(() -> new IllegalArgumentException(INVALID_LINK));
        fresh.setPasswordHash(passwordEncoder.encode(password));
        users.save(fresh);
        tokens.invalidateAllForUser(userId, now);
    }

    private Optional<PasswordResetToken> findValid(String rawToken) {
        if (rawToken == null || !TOKEN_FORMAT.matcher(rawToken).matches()) return Optional.empty();
        LocalDateTime now = LocalDateTime.now();
        return tokens.findByTokenHash(sha256(rawToken))
                .filter(t -> t.getUsedAt() == null)
                .filter(t -> t.getExpiresAt().isAfter(now))
                .filter(t -> t.getUser().isEnabled());
    }

    private String newRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
