/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/SmtpPasswordResetMailer.java
 * หน้าที่: ส่งลิงก์รีเซ็ตรหัสผ่านทางอีเมล (SMTP) นอกโหมดสาธิต
 * ตั้งค่าผ่านตัวแปรสภาพแวดล้อมเท่านั้น: MAIL_HOST, MAIL_USER, MAIL_PASSWORD (ไม่บังคับ: MAIL_PORT ค่าเริ่มต้น 587, MAIL_FROM)
 * ถ้าตั้งไม่ครบ: เขียนคำเตือนลง log และไม่ส่ง (หน้าเว็บยังตอบข้อความเดิม) ห้ามเขียนโทเค็น/ลิงก์ลง log
 * ถูกเรียกโดย: PasswordResetService
 */
package com.workmatch.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
@Profile("!demo & !h2")
public class SmtpPasswordResetMailer implements PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpPasswordResetMailer.class);

    private final JavaMailSender sender;   // null = ตั้งค่าไม่ครบ
    private final String from;
    // ส่งเบื้องหลัง: เวลาตอบของหน้าเว็บไม่ขึ้นกับความช้าของ SMTP (ไม่ให้เดาได้ว่าอีเมลมีบัญชีหรือไม่)
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "password-reset-mail");
        t.setDaemon(true);
        return t;
    });

    public SmtpPasswordResetMailer(@Value("${MAIL_HOST:}") String host,
                                   @Value("${MAIL_PORT:587}") int port,
                                   @Value("${MAIL_USER:}") String user,
                                   @Value("${MAIL_PASSWORD:}") String password,
                                   @Value("${MAIL_FROM:}") String from) {
        if (host.isBlank() || user.isBlank() || password.isBlank()) {
            this.sender = null;
            this.from = null;
            return;
        }
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(host);
        impl.setPort(port);
        impl.setUsername(user);
        impl.setPassword(password);
        impl.setDefaultEncoding("UTF-8");
        Properties props = impl.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        this.sender = impl;
        this.from = from.isBlank() ? user : from;
    }

    @Override
    public void send(String email, String resetLink) {
        if (sender == null) {
            log.warn("ไม่ได้ส่งอีเมลรีเซ็ตรหัสผ่าน: ยังไม่ได้ตั้งตัวแปร MAIL_HOST / MAIL_USER / MAIL_PASSWORD ให้ครบ");
            return;
        }
        executor.submit(() -> {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(from);
                msg.setTo(email);
                msg.setSubject("Workmatch: ลิงก์ตั้งรหัสผ่านใหม่");
                msg.setText("มีคำขอตั้งรหัสผ่านใหม่สำหรับบัญชี Workmatch ของคุณ\n\n"
                        + "เปิดลิงก์นี้ภายใน " + PasswordResetService.TOKEN_TTL_MINUTES + " นาทีเพื่อตั้งรหัสผ่านใหม่:\n"
                        + resetLink + "\n\n"
                        + "ถ้าคุณไม่ได้ขอ ไม่ต้องทำอะไร รหัสผ่านเดิมยังใช้ได้ตามปกติ");
                sender.send(msg);
                log.info("ส่งอีเมลรีเซ็ตรหัสผ่านแล้ว");
            } catch (RuntimeException e) {
                // ไม่เขียนลิงก์/อีเมลลง log
                log.warn("ส่งอีเมลรีเซ็ตรหัสผ่านไม่สำเร็จ: {}", e.getClass().getSimpleName());
            }
        });
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
