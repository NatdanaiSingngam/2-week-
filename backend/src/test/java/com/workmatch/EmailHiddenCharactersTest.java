/*
 * ==== Workmatch · Backend · เทสต์อีเมลที่มีอักขระซ่อน ====
 * หน้าที่: อีเมลที่มีอักขระความกว้างศูนย์/ควบคุมทิศทาง/BOM/NBSP หรือช่องว่างหน้า-หลัง ใช้ได้เหมือนปกติ
 *          ทั้งหน้าสมัครสมาชิก หน้าเข้าสู่ระบบ และหน้าลืมรหัสผ่าน; อีเมลผิดรูปแบบจริงยังถูกปฏิเสธ
 */
package com.workmatch;

import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.PasswordResetTokenRepository;
import com.workmatch.repository.UserRepository;
import com.workmatch.service.EmailNormalizer;
import com.workmatch.service.PasswordResetMailer;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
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
class EmailHiddenCharactersTest {

    private static final String CLEAN = "hidden-chars@test.com";
    // อักขระซ่อนทุกตัวที่ต้องล้าง + NBSP + ช่องว่างหน้า-หลัง
    private static final String DIRTY = " \uFEFF\u200Bhidden-\u200C\u200Dchars@\u2060test.com\u200E\u200F\u00A0 ";

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository tokens;
    @MockBean PasswordResetMailer mailer;
    @MockBean NlpClient nlpClient;

    @BeforeEach
    void setUp() {
        tokens.deleteAll();
        for (String e : List.of(CLEAN, "bad-format@test")) users.findByEmail(e).ifPresent(users::delete);
    }

    @Test
    void normalizerRemovesInvisibleCharactersKeepsCase() {
        assertThat(EmailNormalizer.clean(DIRTY)).isEqualTo(CLEAN);
        assertThat(EmailNormalizer.clean("\u200BMixed.Case@Test.COM ")).isEqualTo("Mixed.Case@Test.COM");
        assertThat(EmailNormalizer.clean(null)).isEmpty();
        assertThat(EmailNormalizer.isValid(EmailNormalizer.clean(DIRTY))).isTrue();
        for (String bad : List.of("abc", "abc@", "a b@test.com", "a@test", "@test.com", "a@@test.com")) {
            assertThat(EmailNormalizer.isValid(EmailNormalizer.clean(bad))).as(bad).isFalse();
        }
    }

    @Test
    void registerStoresCleanEmailThenLoginAndForgotWorkWithHiddenCharacters() throws Exception {
        mvc.perform(post("/register").with(csrf()).param("displayName", "ผู้ใช้ อักขระซ่อน")
                        .param("email", DIRTY).param("password", "password123").param("role", "STUDENT"))
                .andExpect(redirectedUrl("/login?registered"));
        assertThat(users.findByEmail(CLEAN)).isPresent();

        mvc.perform(formLogin("/login").user(DIRTY).password("password123")).andExpect(authenticated());
        mvc.perform(formLogin("/login").user("  " + CLEAN + "\u00A0").password("password123")).andExpect(authenticated());

        mvc.perform(post("/forgot-password").with(csrf()).param("email", DIRTY))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้")));
        verify(mailer).send(eq(CLEAN), anyString());
    }

    @Test
    void realFormatErrorsAreStillRejectedOnAllThreePages() throws Exception {
        mvc.perform(post("/register").with(csrf()).param("displayName", "ผู้ใช้ ผิดรูปแบบ")
                        .param("email", "bad-format@test").param("password", "password123").param("role", "STUDENT"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("รูปแบบอีเมลไม่ถูกต้อง")));
        assertThat(users.findByEmail("bad-format@test")).isEmpty();

        mvc.perform(formLogin("/login").user("not an email").password("password123")).andExpect(unauthenticated());

        mvc.perform(post("/forgot-password").with(csrf()).param("email", "abc@"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("รูปแบบอีเมลไม่ถูกต้อง")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("ถ้ามีบัญชีนี้"))));
        verify(mailer, never()).send(anyString(), anyString());
    }

    @Test
    void emailFieldsAreTextWithEmailKeyboard() throws Exception {
        String attrs = "type=\"text\" inputmode=\"email\" autocomplete=\"email\"";
        mvc.perform(get("/login")).andExpect(content().string(containsString(attrs)));
        mvc.perform(get("/forgot-password")).andExpect(content().string(containsString(attrs)));
        mvc.perform(get("/register")).andExpect(content().string(containsString(attrs)))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("type=\"email\""))));
    }
}
