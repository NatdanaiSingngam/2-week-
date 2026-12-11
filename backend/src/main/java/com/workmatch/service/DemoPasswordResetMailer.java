/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/DemoPasswordResetMailer.java
 * หน้าที่: โหมดสาธิต (profile demo หรือ h2): ไม่ส่งอีเมลจริง เขียนลิงก์รีเซ็ตลง log และให้หน้าเว็บแสดงลิงก์
 * ถูกเรียกโดย: PasswordResetService
 */
package com.workmatch.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"demo", "h2"})
public class DemoPasswordResetMailer implements PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(DemoPasswordResetMailer.class);

    @Override
    public void send(String email, String resetLink) {
        // โหมดสาธิตเท่านั้นที่เขียนลิงก์ (มีโทเค็นจริง) ลง log
        log.info("[demo] ลิงก์รีเซ็ตรหัสผ่านสำหรับ {}: {}", email, resetLink);
    }

    @Override
    public boolean showsLinkOnPage() {
        return true;
    }
}
