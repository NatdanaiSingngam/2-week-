/*
 * ==== Workmatch · Backend · เทสต์ลืมรหัสผ่าน (UC-02) ====
 * หน้าที่: ตอบข้อความเดียวกันเสมอ, รีเซ็ตแล้วล็อกอินด้วยรหัสใหม่ได้, โทเค็นใช้ครั้งเดียว/หมดอายุ/ถูกยกเลิกเมื่อขอใหม่,
 *          บัญชีถูกระงับไม่ได้โทเค็น, จำกัด 3 คำขอต่อชั่วโมง, ฐานข้อมูลไม่มีโทเค็นดิบ, หน้า login มีลิงก์
 * ข้อมูลในเทสต์เป็นข้อมูลสมมติ
 */
package com.workmatch;

import com.workmatch.entity.PasswordResetToken;
import com.workmatch.entity.User;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.PasswordResetTokenRepository;
import com.workmatch.repository.UserRepository;
import com.workmatch.service.PasswordResetMailer;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetTest {

    private static final String KNOWN = "pr-known@test.com";
    private static final String SUSPENDED = "pr-suspended@test.com";
    private static final String OLD_PW = "oldpass123";
    private static final String NEW_PW = "newpass456";

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository tokens;
    @Autowired JdbcTemplate jdbc;
    @MockBean PasswordResetMailer mailer;
    @MockBean NlpClient nlpClient;

    private User known;

    @BeforeEach
    void setUp() {
        tokens.deleteAll();
        for (String email : List.of(KNOWN, SUSPENDED)) users.findByEmail(email).ifPresent(users::delete);
        known = registration.register("ผู้ใช้ ลืมรหัส", KNOWN, OLD_PW, "STUDENT");
        User suspended = registration.register("ผู้ใช้ ถูกระงับ", SUSPENDED, OLD_PW, "STUDENT");
        suspended.setEnabled(false);
        users.save(suspended);
        reset(mailer);
    }

    private String request(String email) throws Exception {
        return mvc.perform(post("/forgot-password").with(csrf()).param("email", email))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** ขอลิงก์แล้วคืนโทเค็นดิบที่ถูกส่งให้ mailer */
    private String requestToken(String email) throws Exception {
        clearInvocations(mailer);
        request(email);
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).send(eq(email), link.capture());
        assertThat(link.getValue()).contains("/reset-password?token=");
        return link.getValue().substring(link.getValue().indexOf("token=") + 6);
    }

    private void resetWith(String token, String pw) throws Exception {
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", pw).param("confirmPassword", pw))
                .andExpect(redirectedUrl("/login?reset"));
    }

    private static String stripCsrf(String html) {
        return html.replaceAll("name=\"_csrf\" value=\"[^\"]*\"", "name=\"_csrf\"");
    }

    @Test
    void unknownKnownAndSuspendedEmailsGetTheSameResponse() throws Exception {
        String unknown = request("nobody-here@test.com");
        String knownPage = request(KNOWN);
        String suspendedPage = request(SUSPENDED);
        assertThat(unknown).contains("ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้");
        assertThat(stripCsrf(knownPage)).isEqualTo(stripCsrf(unknown));
        assertThat(stripCsrf(suspendedPage)).isEqualTo(stripCsrf(unknown));
        assertThat(unknown).doesNotContain("โหมดสาธิต");
        verify(mailer, times(1)).send(anyString(), anyString());
    }

    @Test
    void resetThenLoginWithNewPasswordOnly() throws Exception {
        String token = requestToken(KNOWN);
        mvc.perform(get("/reset-password").param("token", token))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"confirmPassword\"")));
        resetWith(token, NEW_PW);
        mvc.perform(formLogin("/login").user(KNOWN).password(NEW_PW)).andExpect(authenticated());
        mvc.perform(formLogin("/login").user(KNOWN).password(OLD_PW)).andExpect(unauthenticated());
    }

    @Test
    void tokenCannotBeUsedTwice() throws Exception {
        String token = requestToken(KNOWN);
        resetWith(token, NEW_PW);
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", "another999").param("confirmPassword", "another999"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว")));
        mvc.perform(formLogin("/login").user(KNOWN).password(NEW_PW)).andExpect(authenticated());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = requestToken(KNOWN);
        PasswordResetToken t = tokens.findAll().get(0);
        t.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        tokens.save(t);
        mvc.perform(get("/reset-password").param("token", token))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"confirmPassword\""))));
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", NEW_PW).param("confirmPassword", NEW_PW))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว")));
        mvc.perform(formLogin("/login").user(KNOWN).password(OLD_PW)).andExpect(authenticated());
    }

    @Test
    void tokenExpiresAfterThirtyMinutes() throws Exception {
        requestToken(KNOWN);
        PasswordResetToken t = tokens.findAll().get(0);
        assertThat(java.time.Duration.between(t.getCreatedAt(), t.getExpiresAt()).toMinutes()).isEqualTo(30);
    }

    @Test
    void newRequestInvalidatesOlderToken() throws Exception {
        String first = requestToken(KNOWN);
        String second = requestToken(KNOWN);
        mvc.perform(post("/reset-password").with(csrf()).param("token", first)
                        .param("password", NEW_PW).param("confirmPassword", NEW_PW))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว")));
        resetWith(second, NEW_PW);
    }

    @Test
    void suspendedAccountGetsNoToken() throws Exception {
        request(SUSPENDED);
        assertThat(tokens.count()).isZero();
        verify(mailer, never()).send(anyString(), anyString());
    }

    @Test
    void atMostThreeRequestsPerHourPerEmail() throws Exception {
        for (int i = 0; i < 4; i++) {
            assertThat(request(KNOWN)).contains("ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้");
        }
        assertThat(tokens.findByUser_IdOrderByCreatedAtAsc(known.getId())).hasSize(3);
        verify(mailer, times(3)).send(eq(KNOWN), anyString());
    }

    @Test
    void databaseStoresOnlyTokenHash() throws Exception {
        String token = requestToken(KNOWN);
        List<Map<String, Object>> rows = jdbc.queryForList("select * from password_reset_tokens");
        assertThat(rows).hasSize(1);
        for (Object value : rows.get(0).values()) {
            assertThat(String.valueOf(value)).doesNotContain(token);
        }
        String expected = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        assertThat(rows.get(0).get("token_hash")).isEqualTo(expected);
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void passwordRulesMatchRegistrationAndKeepTokenUsable() throws Exception {
        String token = requestToken(KNOWN);
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", "short7").param("confirmPassword", "short7"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("รหัสผ่านต้องยาวอย่างน้อย 8 ตัวอักษร")));
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", NEW_PW).param("confirmPassword", NEW_PW + "x"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("รหัสผ่านและยืนยันรหัสผ่านไม่ตรงกัน")));
        resetWith(token, NEW_PW);
    }

    @Test
    void pagesAreOpenWithoutLoginButStillNeedCsrf() throws Exception {
        mvc.perform(get("/forgot-password")).andExpect(status().isOk());
        mvc.perform(get("/reset-password").param("token", "bogus")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลิงก์นี้ใช้ไม่ได้หรือหมดอายุแล้ว")));
        mvc.perform(post("/forgot-password").param("email", KNOWN)).andExpect(status().isForbidden());
        assertThat(tokens.count()).isZero();
    }

    @Test
    void loginPageLinksToForgotPassword() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("href=\"/forgot-password\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ลืมรหัสผ่าน?")));
    }
}
