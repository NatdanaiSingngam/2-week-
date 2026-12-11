/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/DisabledPasswordResetMailer.java
 * หน้าที่: ยังไม่ได้ตั้ง SMTP และไม่ใช่ profile demo: ไม่ส่งอะไร เขียนคำเตือนลง log (ไม่มีลิงก์/อีเมลใน log)
 * สร้างโดย: PasswordResetMailConfig
 */
package com.workmatch.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DisabledPasswordResetMailer implements PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(DisabledPasswordResetMailer.class);

    @Override
    public void send(String email, String resetLink) {
        log.warn("ไม่ได้ส่งอีเมลรีเซ็ตรหัสผ่าน: ยังไม่ได้ตั้งตัวแปร MAIL_HOST / MAIL_USER / MAIL_PASSWORD ให้ครบ");
    }
}
