/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/SmtpPasswordResetMailer.java
 * หน้าที่: ส่งลิงก์รีเซ็ตรหัสผ่านทางอีเมลจริง (SMTP + STARTTLS) แบบเบื้องหลัง ไม่บล็อกคำขอ
 *          ไม่แสดงลิงก์บนหน้า ไม่เขียนลิงก์/โทเค็น/รหัสผ่าน/อีเมลเต็มลง log ส่งไม่สำเร็จ = log แบบปิดบังอีเมล
 * สร้างโดย: PasswordResetMailConfig (เมื่อตั้ง MAIL_HOST / MAIL_USER / MAIL_PASSWORD ครบ)
 */
package com.workmatch.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SmtpPasswordResetMailer implements PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpPasswordResetMailer.class);
    public static final String SUBJECT = "รีเซ็ตรหัสผ่าน Workmatch";

    private final JavaMailSender sender;
    private final String from;
    // ส่งเบื้องหลัง: เวลาตอบของหน้าเว็บไม่ขึ้นกับความช้า/ความล้มเหลวของ SMTP
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "password-reset-mail");
        t.setDaemon(true);
        return t;
    });

    public SmtpPasswordResetMailer(JavaMailSender sender, String from) {
        this.sender = sender;
        this.from = from;
    }

    @Override
    public void send(String email, String resetLink) {
        try {
            executor.submit(() -> deliver(email, resetLink));
        } catch (RuntimeException e) {
            log.error("ส่งอีเมลรีเซ็ตรหัสผ่านไม่สำเร็จ ({}): {}", mask(email), e.getClass().getSimpleName());
        }
    }

    private void deliver(String email, String resetLink) {
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(email);
            msg.setSubject(SUBJECT);
            msg.setText(body(resetLink));
            sender.send(msg);
            log.info("ส่งอีเมลรีเซ็ตรหัสผ่านแล้ว ({})", mask(email));
        } catch (RuntimeException e) {
            log.error("ส่งอีเมลรีเซ็ตรหัสผ่านไม่สำเร็จ ({}): {}", mask(email), e.getClass().getSimpleName());
        }
    }

    static String body(String resetLink) {
        return "มีคำขอตั้งรหัสผ่านใหม่สำหรับบัญชี Workmatch ของคุณ\n\n"
                + "เปิดลิงก์นี้เพื่อตั้งรหัสผ่านใหม่ (ใช้ได้ " + PasswordResetService.TOKEN_TTL_MINUTES + " นาที และใช้ได้ครั้งเดียว):\n"
                + resetLink + "\n\n"
                + "ถ้าคุณไม่ได้ขอ ไม่ต้องทำอะไร รหัสผ่านเดิมยังใช้ได้ตามปกติ\n";
    }

    /** a***@example.com : ไม่เปิดเผยที่อยู่อีเมลทั้งหมดใน log */
    static String mask(String email) {
        if (email == null) return "?";
        int at = email.indexOf('@');
        if (at <= 0) return "***";
        return email.charAt(0) + "***" + email.substring(at);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
