/*
 * ==== Workmatch · Backend · เทสต์ลืมรหัสผ่าน: ตั้ง SMTP ครบ ====
 * ตัวส่งอีเมลเป็น mock (ไม่ส่งออกเครือข่ายจริง) ค่า MAIL_* เป็นค่าสมมติ ไม่ใช่บัญชีจริง
 * ตรวจ: เรียกตัวส่ง, หน้าไม่มีลิงก์, log ไม่มีลิงก์/โทเค็น, ส่งล้มเหลวหน้าเว็บยังตอบเหมือนเดิม
 */
package com.workmatch;

import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.PasswordResetTokenRepository;
import com.workmatch.repository.UserRepository;
import com.workmatch.service.RegistrationService;
import com.workmatch.service.SmtpPasswordResetMailer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "MAIL_HOST=smtp.example.invalid",
        "MAIL_USER=sender@example.invalid",
        "MAIL_PASSWORD=dummy-not-a-secret",
        "APP_BASE_URL=https://workmatch.example.invalid/"
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetSmtpModeTest {

    private static final String EMAIL = "pr-smtp@test.com";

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
        registration.register("ผู้ใช้ ส่งเมลจริง", EMAIL, "oldpass123", "STUDENT");
        reset(mailSender);
    }

    private String request(String email) throws Exception {
        return mvc.perform(post("/forgot-password").with(csrf()).param("email", email))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void sendsRealMailAndNeverShowsOrLogsTheLink(CapturedOutput output) throws Exception {
        String page = request(EMAIL);
        ArgumentCaptor<SimpleMailMessage> msg = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(msg.capture());
        assertThat(msg.getValue().getTo()).containsExactly(EMAIL);
        assertThat(msg.getValue().getFrom()).isEqualTo("sender@example.invalid");
        assertThat(msg.getValue().getSubject()).isEqualTo(SmtpPasswordResetMailer.SUBJECT);
        assertThat(msg.getValue().getText()).contains("https://workmatch.example.invalid/reset-password?token=");

        assertThat(page).contains("ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้")
                .doesNotContain("reset-password?token=").doesNotContain("โหมดสาธิต");
        String token = msg.getValue().getText().replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        assertThat(output.getAll()).doesNotContain(token).doesNotContain("reset-password?token=")
                .doesNotContain("dummy-not-a-secret").doesNotContain(EMAIL);
    }

    @Test
    void failedDeliveryStillAnswersTheSameMessage(CapturedOutput output) throws Exception {
        String unknown = request("nobody-smtp@test.com");
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(SimpleMailMessage.class));
        String known = request(EMAIL);
        verify(mailSender, timeout(5000)).send(any(SimpleMailMessage.class));
        String strip = "name=\"_csrf\" value=\"[^\"]*\"";
        assertThat(known.replaceAll(strip, "")).isEqualTo(unknown.replaceAll(strip, ""));
        assertThat(output.getAll()).doesNotContain(EMAIL);
    }
}
