/*
 * ==== Workmatch · Backend · เทสต์ mailer ของลืมรหัสผ่าน ====
 * หน้าที่: เลือกโหมดจากตัวแปรสภาพแวดล้อม, เนื้อหาอีเมล, ปิดบังอีเมลใน log, ส่งล้มเหลวไม่โยน exception
 * ใช้ mock ทั้งหมด ไม่ส่งออกเครือข่ายจริง
 */
package com.workmatch.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static com.workmatch.service.PasswordResetMailConfig.Mode.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PasswordResetMailerTest {

    @Test
    void modeDependsOnCompleteSmtpSettingsThenDemoProfile() {
        assertThat(PasswordResetMailConfig.chooseMode("smtp.example.invalid", "u", "p", false)).isEqualTo(SMTP);
        assertThat(PasswordResetMailConfig.chooseMode("smtp.example.invalid", "u", "p", true)).isEqualTo(SMTP);
        assertThat(PasswordResetMailConfig.chooseMode("smtp.example.invalid", "u", "", true)).isEqualTo(DEMO);
        assertThat(PasswordResetMailConfig.chooseMode("", "u", "p", false)).isEqualTo(DISABLED);
        assertThat(PasswordResetMailConfig.chooseMode(null, null, null, false)).isEqualTo(DISABLED);
    }

    @Test
    void onlyDemoMailerShowsLinkOnPage() {
        assertThat(new DemoPasswordResetMailer().showsLinkOnPage()).isTrue();
        assertThat(new DisabledPasswordResetMailer().showsLinkOnPage()).isFalse();
        SmtpPasswordResetMailer smtp = new SmtpPasswordResetMailer(mock(JavaMailSender.class), "from@example.invalid");
        assertThat(smtp.showsLinkOnPage()).isFalse();
        smtp.shutdown();
    }

    @Test
    void thaiEmailBodyHasLinkLifetimeAndIgnoreNote() {
        String body = SmtpPasswordResetMailer.body("http://localhost:8080/reset-password?token=abc");
        assertThat(SmtpPasswordResetMailer.SUBJECT).isEqualTo("รีเซ็ตรหัสผ่าน Workmatch");
        assertThat(body).contains("http://localhost:8080/reset-password?token=abc").contains("30 นาที")
                .contains("ถ้าคุณไม่ได้ขอ ไม่ต้องทำอะไร");
    }

    @Test
    void logMaskHidesFullAddress() {
        assertThat(SmtpPasswordResetMailer.mask("somchai@example.com")).isEqualTo("s***@example.com");
        assertThat(SmtpPasswordResetMailer.mask("bad")).isEqualTo("***");
    }

    @Test
    void failedDeliveryDoesNotThrow() {
        JavaMailSender sender = mock(JavaMailSender.class);
        doThrow(new MailSendException("down")).when(sender).send(any(SimpleMailMessage.class));
        SmtpPasswordResetMailer smtp = new SmtpPasswordResetMailer(sender, "from@example.invalid");
        assertThatCode(() -> smtp.send("someone@example.invalid", "http://x/reset-password?token=t")).doesNotThrowAnyException();
        verify(sender, timeout(5000)).send(any(SimpleMailMessage.class));
        smtp.shutdown();
    }

    @Test
    void disabledMailerDoesNotThrow() {
        assertThatCode(() -> new DisabledPasswordResetMailer().send("a@example.invalid", "link")).doesNotThrowAnyException();
    }
}
