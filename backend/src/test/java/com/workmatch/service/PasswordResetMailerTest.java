/*
 * ==== Workmatch · Backend · เทสต์ mailer ของลืมรหัสผ่าน ====
 * หน้าที่: โหมดสาธิตแสดงลิงก์บนหน้าได้, SMTP ที่ตั้งค่าไม่ครบไม่โยน exception และไม่แสดงลิงก์
 */
package com.workmatch.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class PasswordResetMailerTest {

    @Test
    void demoMailerShowsLinkOnPage() {
        assertThat(new DemoPasswordResetMailer().showsLinkOnPage()).isTrue();
    }

    @Test
    void smtpMailerWithoutSettingsDoesNotThrowOrShowLink() {
        SmtpPasswordResetMailer smtp = new SmtpPasswordResetMailer("", 587, "", "", "");
        assertThat(smtp.showsLinkOnPage()).isFalse();
        assertThatCode(() -> smtp.send("someone@test.com", "http://localhost/reset-password?token=x")).doesNotThrowAnyException();
        smtp.shutdown();
    }
}
