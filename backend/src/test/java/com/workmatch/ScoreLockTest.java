/*
 * ==== Workmatch · Backend · เทสต์โมดูล 7 ====
 * หน้าที่: ล็อกคะแนน ณ วันที่สมัคร (job_applications) และใช้ในหน้าบริษัท / CSV / การคัดกรอง, ป้ายระดับอ่านจากค่าเดียว
 */
package com.workmatch;

import com.workmatch.entity.JobApplication;
import com.workmatch.entity.JobScreeningCriteria;
import com.workmatch.entity.JobStatus;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.nlp.NlpUnavailableException;
import com.workmatch.repository.*;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ScoreLockTest {

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired DictionaryService dictionary;
    @Autowired UserRepository users;
    @Autowired CompanyProfileRepository companyProfiles;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired JobApplicationRepository applications;
    @Autowired JobScreeningCriteriaRepository criteria;
    @Autowired BookmarkRepository bookmarks;
    @Autowired MatchRepository matches;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor company = user("m7-co@test.com").roles("COMPANY");
    private final RequestPostProcessor student = user("m7-st@test.com").roles("STUDENT");

    private User companyUser;
    private User studentUser;
    private Long jobId;

    @BeforeEach
    void setUp() throws Exception {
        criteria.deleteAll();
        applications.deleteAll();
        bookmarks.deleteAll();
        matches.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        users.deleteAll();
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        stubScore(62.5);
        companyUser = registration.register("บริษัท โมดูลเจ็ด", "m7-co@test.com", "password123", "COMPANY");
        TestCompanies.approve(companyProfiles, companyUser); // โมดูล 5: บริษัทต้องได้รับอนุมัติก่อนลงประกาศ
        studentUser = registration.register("นักศึกษา โมดูลเจ็ด", "m7-st@test.com", "password123", "STUDENT");
        mvc.perform(post("/company/jobs").with(csrf()).with(company).param("title", "ตำแหน่งโมดูลเจ็ด").param("description", "ใช้ Java"));
        mvc.perform(post("/student/resume").with(csrf()).with(student).param("text", "เขียน Java"));
        jobId = jobs.findByCompanyId(companyUser.getId()).get(0).getId();
    }

    private void stubScore(double score) {
        when(nlpClient.match(anyList(), anyList(), any())).thenReturn(new MatchResult(score, score, List.of("Java"), List.of("SQL"),
                "tfidf-cosine-v1", Map.of("java", 1.3, "sql", 1.9)));
    }

    private JobApplication apply() throws Exception {
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(student));
        return applications.findByStudentIdAndJobId(studentUser.getId(), jobId).orElseThrow();
    }

    private String page(String url) throws Exception {
        return mvc.perform(get(url).with(company)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void applyingLocksTheScoreWithEverythingNeededToExplainIt() throws Exception {
        JobApplication a = apply();

        assertThat(a.isScoreLocked()).isTrue();
        assertThat(a.getLockedScore()).isEqualByComparingTo(new BigDecimal("62.5"));
        assertThat(a.getLockedMatchedSkills()).contains("Java");
        assertThat(a.getLockedMissingSkills()).contains("SQL");
        assertThat(a.getLockedResumeSkills()).contains("Java");
        assertThat(a.getLockedJobSkills()).contains("Java");
        assertThat(a.getLockedIdf()).contains("\"java\"").contains("1.3");
        assertThat(a.getScoreFormulaVersion()).isEqualTo("tfidf-cosine-v1");
        assertThat(a.getScoreDictionaryVersion()).hasSize(12);
        assertThat(a.getScoreLockedAt()).isNotNull();
    }

    @Test
    void theLockedScoreDoesNotChangeWhenTheFormulaResumeOrJobChangeLater() throws Exception {
        JobApplication a = apply();
        String firstPage = page("/company/applications/" + a.getId());
        assertThat(firstPage).contains("คะแนน ณ วันที่สมัคร 62.5%");

        stubScore(99.0); // สูตร/คลังเอกสารเปลี่ยน แล้วคำนวณทั้งระบบใหม่
        mvc.perform(post("/admin/matches/recalculate").with(csrf()).with(user("m7-ad@test.com").roles("ADMIN")));
        mvc.perform(post("/student/resume").with(csrf()).with(student).param("text", "เขียน Java และ SQL"));

        assertThat(matches.findAll()).allSatisfy(m -> assertThat(m.getScore()).isEqualByComparingTo(new BigDecimal("99.0")));
        assertThat(applications.findById(a.getId()).orElseThrow().getLockedScore()).isEqualByComparingTo(new BigDecimal("62.5"));
        assertThat(page("/company/applications/" + a.getId())).contains("คะแนน ณ วันที่สมัคร 62.5%").doesNotContain("99.0%");
        assertThat(page("/company/applications")).contains("คะแนน ณ วันที่สมัคร").contains("62.5%").doesNotContain("99.0%");
    }

    @Test
    void closingTheJobDeletesTheMatchRowsButKeepsTheLockedScore() throws Exception {
        JobApplication a = apply();
        assertThat(matches.findAll()).isNotEmpty();

        mvc.perform(post("/company/jobs/" + jobId + "/status").with(csrf()).with(company).param("status", "CLOSED"));

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.CLOSED);
        assertThat(matches.findAll()).isEmpty(); // ผลจับคู่ของประกาศที่ปิดถูกลบ (พฤติกรรมเดิม)
        JobApplication kept = applications.findById(a.getId()).orElseThrow();
        assertThat(kept.getLockedScore()).isEqualByComparingTo(new BigDecimal("62.5"));
        assertThat(kept.getLockedIdf()).isNotNull();
        assertThat(page("/company/applications/" + a.getId())).contains("คะแนน ณ วันที่สมัคร 62.5%");
    }

    @Test
    void anOldApplicationWithoutALockShowsNotLockedAndIsNotBackfilled() throws Exception {
        JobApplication a = apply();
        // จำลองใบสมัครก่อนมีการล็อก: ล้างคอลัมน์ล็อกด้วย SQL เพราะไม่มี setter (ตามจริงคือค่า null จากคอลัมน์ที่เพิ่มทีหลัง)
        com.workmatch.entity.JobApplication old = new JobApplication();
        old.setStudent(registration.register("นักศึกษา เก่า", "m7-old@test.com", "password123", "STUDENT"));
        old.setJob(jobs.findById(jobId).orElseThrow());
        applications.save(old);
        assertThat(old.isScoreLocked()).isFalse();

        String list = page("/company/applications");
        assertThat(list).contains("ยังไม่ล็อก").contains("62.5%");
        String csv = mvc.perform(get("/company/jobs/" + jobId + "/applicants.csv").with(company)).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("คะแนน ณ วันที่สมัคร (%)").contains("62.5").contains("ยังไม่ล็อก");
        assertThat(page("/company/applications/" + old.getId())).contains("ยังไม่ล็อกคะแนน ณ วันที่สมัคร");
        assertThat(applications.findById(old.getId()).orElseThrow().getLockedScore()).isNull();
        assertThat(a.getId()).isNotEqualTo(old.getId());
    }

    @Test
    void screeningMinimumScoreUsesTheLockedScoreNotTheLiveMatchRow() throws Exception {
        JobScreeningCriteria c = new JobScreeningCriteria();
        c.setJob(jobs.findById(jobId).orElseThrow());
        c.setMinMatchScore(new BigDecimal("80"));
        criteria.save(c);
        JobApplication a = apply();      // ล็อกที่ 62.5 (ต่ำกว่า 80)
        stubScore(95.0);                 // คะแนนสดเปลี่ยนเป็น 95 หลังจากนั้น
        mvc.perform(post("/admin/matches/recalculate").with(csrf()).with(user("m7-ad@test.com").roles("ADMIN")));

        String detail = page("/company/applications/" + a.getId());
        assertThat(detail).contains("คะแนน ณ วันที่สมัคร 62.5%").contains("ต่ำกว่าเกณฑ์");
        assertThat(page("/company/applications?screen=FAIL")).contains("นักศึกษา โมดูลเจ็ด");
    }

    @Test
    void applyingStillWorksWhenNlpIsDownButTheApplicationIsNotLocked() throws Exception {
        when(nlpClient.match(anyList(), anyList(), any())).thenThrow(new NlpUnavailableException());
        JobApplication a = apply();
        assertThat(a.getId()).isNotNull();
        assertThat(a.isScoreLocked()).isFalse();
    }

    @Test
    void dictionaryVersionChangesOnlyWhenTheDictionaryChanges() {
        String v1 = dictionary.version();
        assertThat(dictionary.version()).isEqualTo(v1);
        dictionary.addSkill("Zzzlang", "programming");
        assertThat(dictionary.version()).isNotEqualTo(v1);
    }

    @Test
    void levelBandsComeFromOneConstantAndTheDashboardLegendUsesIt() throws Exception {
        assertThat(com.workmatch.service.MatchLevels.SUITABLE_MIN).isEqualTo(70.0);
        assertThat(com.workmatch.service.MatchLevels.UNSUITABLE_MAX).isEqualTo(40.0);
        String dash = mvc.perform(get("/student/dashboard").with(student)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(dash).contains("เหมาะ 70–100%").contains("ปานกลาง มากกว่า 40 ถึงต่ำกว่า 70%").contains("ไม่เหมาะ 0–40%")
                .doesNotContain("90–100%").doesNotContain("41–89%");
    }
}
