/*
 * ==== Workmatch · Backend · เทสต์โมดูล 5 ====
 * หน้าที่: บริษัทต้องยืนยันตัวตนก่อนใช้งาน, ซ่อนประกาศจากนักศึกษา, บัญชีถูกระงับใช้ต่อไม่ได้ทันที
 */
package com.workmatch;

import com.workmatch.entity.ApplicationStatus;
import com.workmatch.entity.User;
import com.workmatch.entity.VerificationStatus;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CompanyVerificationTest {

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired UserRepository users;
    @Autowired CompanyProfileRepository companyProfiles;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired JobApplicationRepository applications;
    @Autowired BookmarkRepository bookmarks;
    @Autowired MatchRepository matches;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor company = user("m5-co@test.com").roles("COMPANY");
    private final RequestPostProcessor student = user("m5-st@test.com").roles("STUDENT");
    private final RequestPostProcessor admin = user("m5-ad@test.com").roles("ADMIN");

    private User companyUser;
    private User studentUser;

    @BeforeEach
    void setUp() {
        applications.deleteAll();
        bookmarks.deleteAll();
        matches.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        users.deleteAll();
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        when(nlpClient.match(anyList(), anyList(), any()))
                .thenReturn(new MatchResult(80.0, 80.0, List.of("Java"), List.of()));
        companyUser = registration.register("บริษัท โมดูลห้า", "m5-co@test.com", "password123", "COMPANY");
        studentUser = registration.register("นักศึกษา โมดูลห้า", "m5-st@test.com", "password123", "STUDENT");
        registration.createAdmin("แอดมิน", "m5-ad@test.com", "password123");
    }

    private void setStatus(VerificationStatus status) {
        TestCompanies.status(companyProfiles, companyUser, status);
    }

    /** บริษัทที่ผ่านแล้วลงประกาศ 1 ตำแหน่ง และนักศึกษามีเรซูเม่ (จึงมีผลจับคู่) */
    private Long publishedJob() throws Exception {
        setStatus(VerificationStatus.APPROVED);
        mvc.perform(post("/company/jobs").with(csrf()).with(company)
                .param("title", "ตำแหน่งทดสอบโมดูลห้า").param("description", "ใช้ Java"));
        mvc.perform(post("/student/resume").with(csrf()).with(student).param("text", "เขียน Java"));
        return jobs.findByCompanyId(companyUser.getId()).get(0).getId();
    }

    private String page(String url, RequestPostProcessor as) throws Exception {
        return mvc.perform(get(url).with(as)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void unverifiedCompanyCanOnlyUseTheProfilePage() throws Exception {
        for (VerificationStatus status : List.of(VerificationStatus.NONE, VerificationStatus.PENDING, VerificationStatus.REJECTED)) {
            setStatus(status);
            for (String url : List.of("/company/jobs", "/company/postings", "/company/jobs/new", "/company/applications",
                    "/company/jobs/1", "/company/jobs/1/applicants.csv", "/company/applications/1/resume")) {
                mvc.perform(get(url).with(company)).andExpect(redirectedUrl("/company/profile"));
            }
            mvc.perform(post("/company/jobs").with(csrf()).with(company).param("title", "ห้ามสร้าง").param("description", "Java"))
                    .andExpect(redirectedUrl("/company/profile"));
            assertThat(jobs.findByCompanyId(companyUser.getId())).isEmpty();
            assertThat(page("/company/profile", company))
                    .contains("ใช้ได้เฉพาะหน้านี้").doesNotContain("href=\"/company/postings\"").doesNotContain("href=\"/company/jobs/new\"");
        }
        setStatus(VerificationStatus.APPROVED);
        mvc.perform(get("/company/jobs").with(company)).andExpect(status().isOk());
        assertThat(page("/company/profile", company))
                .doesNotContain("ใช้ได้เฉพาะหน้านี้").contains("href=\"/company/postings\"").contains("เปลี่ยนเลขนี้จะต้องรออนุมัติใหม่");
    }

    @Test
    void rejectingAnApprovedCompanyHidesItsJobsButKeepsApplications() throws Exception {
        Long jobId = publishedJob();
        mvc.perform(post("/student/jobs/" + jobId + "/bookmark").with(csrf()).with(student));
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(student));
        assertThat(page("/student/jobs", student)).contains("ตำแหน่งทดสอบโมดูลห้า");
        assertThat(page("/student/dashboard", student)).contains("ตำแหน่งทดสอบโมดูลห้า");
        assertThat(page("/admin/companies", admin)).contains("ยกเลิกการอนุมัติ");

        mvc.perform(post("/admin/companies/" + companyUser.getId() + "/review").with(csrf()).with(admin).param("decision", "reject"));

        assertThat(page("/student/jobs", student)).doesNotContain("ตำแหน่งทดสอบโมดูลห้า");
        assertThat(page("/student/dashboard", student)).doesNotContain("ตำแหน่งทดสอบโมดูลห้า");
        assertThat(page("/student/bookmarks", student)).doesNotContain("ตำแหน่งทดสอบโมดูลห้า");
        mvc.perform(get("/student/jobs/" + jobId).with(student)).andExpect(status().isNotFound());
        assertThat(page("/student/applications", student))
                .contains("ตำแหน่งทดสอบโมดูลห้า").contains("ประกาศถูกซ่อน").doesNotContain("href=\"/student/jobs/" + jobId + "\"");
        assertThat(applications.findByStudentIdAndJobId(studentUser.getId(), jobId)).get()
                .extracting(a -> a.getStatus()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(bookmarks.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isTrue();

        // อนุมัติกลับ ทุกอย่างกลับมา
        setStatus(VerificationStatus.APPROVED);
        assertThat(page("/student/jobs", student)).contains("ตำแหน่งทดสอบโมดูลห้า");
        assertThat(page("/student/bookmarks", student)).contains("ตำแหน่งทดสอบโมดูลห้า");
    }

    @Test
    void studentCannotApplyToOrSaveAJobOfAnUnverifiedCompany() throws Exception {
        Long jobId = publishedJob();
        setStatus(VerificationStatus.PENDING);

        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(student)).andExpect(status().isNotFound());
        mvc.perform(post("/student/jobs/" + jobId + "/bookmark").with(csrf()).with(student)).andExpect(status().isNotFound());

        assertThat(applications.findByStudentIdAndJobId(studentUser.getId(), jobId)).isEmpty();
        assertThat(bookmarks.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isFalse();
    }

    @Test
    void changingTaxIdOfAnApprovedCompanyNeedsApprovalAgainAndSaysWhy() throws Exception {
        setStatus(VerificationStatus.APPROVED);
        var p = companyProfiles.findByUserId(companyUser.getId()).orElseThrow();
        p.setTaxId("0105500000011");
        companyProfiles.save(p);

        mvc.perform(post("/company/profile").with(csrf()).with(company)
                        .param("companyName", "บริษัท โมดูลห้า").param("taxId", "0105500000011"))
                .andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        mvc.perform(post("/company/profile").with(csrf()).with(company)
                        .param("companyName", "บริษัท โมดูลห้า").param("taxId", "0105500000029"))
                .andExpect(flash().attribute("message", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("เลขประจำตัวผู้เสียภาษีเปลี่ยน"),
                        org.hamcrest.Matchers.containsString("ประกาศของคุณถูกซ่อน"))));

        assertThat(companyProfiles.findByUserId(companyUser.getId()).orElseThrow().getVerificationStatus())
                .isEqualTo(VerificationStatus.PENDING);
        mvc.perform(get("/company/jobs").with(company)).andExpect(redirectedUrl("/company/profile"));
    }

    @Test
    void suspendedAccountLosesAccessOnTheNextRequestEvenWhenAlreadyLoggedIn() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(formLogin("/login").user("m5-st@test.com").password("password123"))
                .andExpect(redirectedUrl("/student/dashboard"))
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/student/jobs").session(session)).andExpect(status().isOk());

        mvc.perform(post("/admin/users/" + studentUser.getId() + "/toggle").with(csrf()).with(admin));

        mvc.perform(get("/student/jobs").session(session)).andExpect(redirectedUrl("/login?suspended"));
        assertThat(session.isInvalid()).isTrue();
        assertThat(mvc.perform(get("/login").param("suspended", "")).andReturn().getResponse().getContentAsString())
                .contains("บัญชีนี้ใช้งานไม่ได้");
    }

    @Test
    void suspendingAVerifiedCompanyHidesItsJobsUntilTheAccountIsEnabledAgain() throws Exception {
        Long jobId = publishedJob();
        var profile = companyProfiles.findByUserId(companyUser.getId()).orElseThrow();
        profile.setBusinessType("กิจการทดสอบระงับบัญชี");
        companyProfiles.save(profile);
        mvc.perform(post("/student/jobs/" + jobId + "/bookmark").with(csrf()).with(student));
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(student));
        User other = registration.register("นักศึกษา คนที่สอง", "m5-st2@test.com", "password123", "STUDENT");
        RequestPostProcessor second = user("m5-st2@test.com").roles("STUDENT");
        mvc.perform(post("/student/resume").with(csrf()).with(second).param("text", "เขียน Java"));
        assertThat(page("/student/jobs", second)).contains("ตำแหน่งทดสอบโมดูลห้า").contains("กิจการทดสอบระงับบัญชี");

        mvc.perform(post("/admin/users/" + companyUser.getId() + "/toggle").with(csrf()).with(admin));

        // ไม่เห็น (ค้นหา ตัวกรอง แดชบอร์ด รายการที่บันทึก) และเปิดไม่ได้
        for (RequestPostProcessor who : List.of(student, second)) {
            assertThat(page("/student/jobs", who))
                    .doesNotContain("ตำแหน่งทดสอบโมดูลห้า").doesNotContain("กิจการทดสอบระงับบัญชี");
            assertThat(page("/student/dashboard", who)).doesNotContain("ตำแหน่งทดสอบโมดูลห้า");
            assertThat(page("/student/bookmarks", who)).doesNotContain("ตำแหน่งทดสอบโมดูลห้า");
            mvc.perform(get("/student/jobs/" + jobId).with(who)).andExpect(status().isNotFound());
        }
        // บันทึกและสมัครใหม่ไม่ได้
        mvc.perform(post("/student/jobs/" + jobId + "/bookmark").with(csrf()).with(second)).andExpect(status().isNotFound());
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(second)).andExpect(status().isNotFound());
        assertThat(bookmarks.existsByStudentIdAndJobId(other.getId(), jobId)).isFalse();
        assertThat(applications.findByStudentIdAndJobId(other.getId(), jobId)).isEmpty();
        // ใบสมัครและรายการบันทึกเดิมยังเก็บไว้
        assertThat(page("/student/applications", student))
                .contains("ตำแหน่งทดสอบโมดูลห้า").contains("ประกาศถูกซ่อน").doesNotContain("href=\"/student/jobs/" + jobId + "\"");
        assertThat(applications.findByStudentIdAndJobId(studentUser.getId(), jobId)).get()
                .extracting(a -> a.getStatus()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(bookmarks.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isTrue();

        // เปิดบัญชีอีกครั้ง ประกาศกลับมาเห็น เปิด และสมัครได้
        mvc.perform(post("/admin/users/" + companyUser.getId() + "/toggle").with(csrf()).with(admin));
        assertThat(page("/student/jobs", second)).contains("ตำแหน่งทดสอบโมดูลห้า").contains("กิจการทดสอบระงับบัญชี");
        assertThat(page("/student/bookmarks", student)).contains("ตำแหน่งทดสอบโมดูลห้า");
        mvc.perform(get("/student/jobs/" + jobId).with(second)).andExpect(status().isOk());
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(second));
        assertThat(applications.findByStudentIdAndJobId(other.getId(), jobId)).isPresent();
    }
}
