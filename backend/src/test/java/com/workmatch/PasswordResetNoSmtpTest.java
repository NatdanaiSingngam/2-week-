/*
 * ==== Workmatch · Backend · เทสต์ลืมรหัสผ่าน: ไม่ได้ตั้ง SMTP และไม่ใช่ profile demo ====
 * ตรวจ: ไม่เรียกตัวส่งอีเมล ไม่แสดงลิงก์ หน้าเว็บตอบข้อความเดิม (ยังสร้างโทเค็นตามปกติ)
 */
package com.workmatch;

import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.PasswordResetTokenRepository;
import com.workmatch.repository.UserRepository;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"MAIL_HOST=", "MAIL_USER=", "MAIL_PASSWORD="})
@AutoConfigureMockMvc
class PasswordResetNoSmtpTest {

    private static final String EMAIL = "pr-nosmtp@test.com";

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository tokens;
    @MockBean JavaMailSender mailSender;
    @MockBean NlpClient nlpClient;

    @BeforeEach
    void setUp() {
        tokens.deleteAll();
        users.findByEmail(EMAIL).ifPresent(users::delete);
        registration.register("ผู้ใช้ ไม่มีเมล", EMAIL, "oldpass123", "STUDENT");
    }

    @Test
    void noMailerCallNoLinkSameMessage() throws Exception {
        String page = mvc.perform(post("/forgot-password").with(csrf()).param("email", EMAIL))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).contains("ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้")
                .doesNotContain("reset-password?token=").doesNotContain("โหมดสาธิต");
        Thread.sleep(300);
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        assertThat(tokens.count()).isEqualTo(1);
    }
}
