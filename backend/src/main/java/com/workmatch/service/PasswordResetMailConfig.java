/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/PasswordResetMailConfig.java
 * หน้าที่: เลือกวิธีส่งลิงก์รีเซ็ตรหัสผ่าน (UC-02) ตอนเปิดระบบ จากตัวแปรสภาพแวดล้อม
 *   - MAIL_HOST + MAIL_USER + MAIL_PASSWORD ครบ  -> ส่งอีเมลจริงทุก profile (ไม่แสดงลิงก์บนหน้า/ไม่เขียนลง log)
 *   - ไม่ครบ และ profile demo                   -> โหมดสาธิต (เขียนลิงก์ลง log + แสดงบนหน้า)
 *   - ไม่ครบ และไม่ใช่ demo                     -> ไม่ส่ง เขียนคำเตือนลง log (หน้าเว็บตอบข้อความเดิม)
 *   ไม่บังคับ: MAIL_PORT (587), MAIL_FROM (= MAIL_USER), ใช้ STARTTLS ห้ามเก็บค่าจริงในไฟล์
 */
package com.workmatch.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

@Configuration
public class PasswordResetMailConfig {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailConfig.class);

    public enum Mode { SMTP, DEMO, DISABLED }

    /** ตัดสินโหมดจากค่าที่ตั้ง (แยกเป็นเมธอดเพื่อทดสอบได้) */
    public static Mode chooseMode(String host, String user, String password, boolean demoProfile) {
        boolean complete = notBlank(host) && notBlank(user) && notBlank(password);
        if (complete) return Mode.SMTP;
        return demoProfile ? Mode.DEMO : Mode.DISABLED;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /** ตัวส่ง SMTP สร้างจากตัวแปรสภาพแวดล้อม (เทสต์แทนที่ด้วย mock ได้ ไม่ส่งออกเครือข่ายจริง) */
    @Bean
    public JavaMailSender passwordResetMailSender(@Value("${MAIL_HOST:}") String host,
                                                  @Value("${MAIL_PORT:587}") int port,
                                                  @Value("${MAIL_USER:}") String user,
                                                  @Value("${MAIL_PASSWORD:}") String password) {
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(host);
        impl.setPort(port);
        impl.setUsername(user);
        impl.setPassword(password);
        impl.setDefaultEncoding("UTF-8");
        Properties props = impl.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        return impl;
    }

    @Bean
    public PasswordResetMailer passwordResetMailer(Environment env, JavaMailSender passwordResetMailSender,
                                                   @Value("${MAIL_HOST:}") String host,
                                                   @Value("${MAIL_USER:}") String user,
                                                   @Value("${MAIL_PASSWORD:}") String password,
                                                   @Value("${MAIL_FROM:}") String from) {
        Mode mode = chooseMode(host, user, password, env.acceptsProfiles(Profiles.of("demo")));
        // ไม่เขียนค่ารหัสผ่าน/ชื่อผู้ใช้ลง log
        log.info("ลืมรหัสผ่าน: โหมดส่งลิงก์ = {}", mode);
        return switch (mode) {
            case SMTP -> new SmtpPasswordResetMailer(passwordResetMailSender, notBlank(from) ? from.trim() : user.trim());
            case DEMO -> new DemoPasswordResetMailer();
            case DISABLED -> new DisabledPasswordResetMailer();
        };
    }
}
