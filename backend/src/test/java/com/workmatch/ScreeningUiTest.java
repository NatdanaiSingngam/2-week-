/*
 * ==== Workmatch · Backend · ทดสอบ (JUnit) ====
 * ทดสอบ: แผนวันที่ 3–5 ธ.ค. (โมดูล 4 ฝั่ง Frontend)
 *   3 ธ.ค. หน้าผู้สมัครแสดงป้ายผลคัดกรอง + กรองตามผล (ผ่านทุกเกณฑ์ / ไม่ผ่าน / ข้อมูลไม่ครบ / Shortlist)
 *   4 ธ.ค. หน้าผู้สมัครรายคนแสดงเหตุผลคัดกรองรายเกณฑ์
 *   5 ธ.ค. Company Overview: ผู้สมัคร ผ่านคัดกรอง Shortlist และจำนวนแต่ละสถานะ ตรงกับฐานข้อมูล
 * รัน: cd backend แล้ว mvnw test (H2 + NLP จำลอง ไม่ต้องเปิด MySQL/NLP)
 */
package com.workmatch;

import com.workmatch.entity.ApplicationStatus;
import com.workmatch.entity.JobApplication;
import com.workmatch.entity.StudentProfile;
import com.workmatch.entity.User;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ScreeningUiTest {

    private static final List<String> KNOWN = List.of("Java", "Python", "SQL", "Docker", "Git");
    private static final String CS = "วิทยาการคอมพิวเตอร์";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired MatchRepository matches;
    @Autowired JobApplicationRepository applications;
    @Autowired StudentProfileRepository studentProfiles;
    @Autowired JobScreeningCriteriaRepository criteria;
    @Autowired RegistrationService registration;
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor company = user("a@co.com").roles("COMPANY");
    private int studentNo = 0;
    private Long jobId;

    @BeforeEach
    void setUp() throws Exception {
        applications.deleteAll();
        matches.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        criteria.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        users.deleteAll();
        when(nlpClient.extractSkills(anyString())).thenAnswer(inv -> {
            String text = inv.getArgument(0, String.class).toLowerCase(Locale.ROOT);
            List<ExtractedSkill> out = new ArrayList<>();
            for (String s : KNOWN) if (text.contains(s.toLowerCase(Locale.ROOT))) out.add(new ExtractedSkill(s, "programming"));
            return out;
        });
        when(nlpClient.match(anyList(), anyList(), any())).thenAnswer(inv -> {
            List<String> have = inv.getArgument(0);
            List<String> need = inv.getArgument(1);
            List<String> matched = new ArrayList<>(), missing = new ArrayList<>();
            for (String s : need) (have.contains(s) ? matched : missing).add(s);
            double score = need.isEmpty() ? 0 : Math.round(matched.size() * 1000.0 / need.size()) / 10.0;
            return new MatchResult(score, score, matched, missing);
        });
        when(nlpClient.isHealthy()).thenReturn(true);

        // ประกาศ 1 ตำแหน่ง เกณฑ์: GPA >= 3.00 และทักษะบังคับ Java
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        jobId = createJob("Backend Intern", "Java SQL");
        saveCriteria(jobId, "3.0", List.of("Java"));
        // ผ่านทุกเกณฑ์
        student("passer", "Java SQL", new BigDecimal("3.50"));
        apply("passer@test.com");
        // ไม่ผ่าน 1 ข้อ (GPA)
        student("failer", "Java SQL", new BigDecimal("2.80"));
        apply("failer@test.com");
        // ข้อมูลไม่ครบ 1 ข้อ (ไม่ได้กรอก GPA)
        student("nogpa", "Java", null);
        apply("nogpa@test.com");
    }

    // ---------- 3 ธ.ค. ป้ายผลคัดกรอง + ตัวกรอง ----------

    @Test
    void applicantListShowsScreeningBadgeReasonAndFilters() throws Exception {
        String html = page("/company/jobs/" + jobId);
        assertThat(html).contains("ผ่านทุกเกณฑ์").contains("ไม่ผ่าน 1 ข้อ").contains("ข้อมูลไม่ครบ 1 ข้อ")
                .contains("GPA 2.80 ต่ำกว่าเกณฑ์ 3.00")            // เหตุผลสั้นของข้อที่ไม่ผ่าน
                .contains("ทั้งหมด (3)").contains("ผ่านทุกเกณฑ์ (1)").contains("ไม่ผ่าน (1)")
                .contains("ข้อมูลไม่ครบ (1)").contains("Shortlist (0)");

        // กรองเฉพาะผ่านทุกเกณฑ์
        html = page("/company/jobs/" + jobId + "?tab=PENDING&screen=PASS");
        assertThat(html).contains("passer").doesNotContain("failer").doesNotContain("nogpa");
        html = page("/company/jobs/" + jobId + "?tab=PENDING&screen=FAIL");
        assertThat(html).contains("failer").doesNotContain("passer");

        // Shortlist ที่บริษัทเลือกเอง (ไม่ขึ้นกับผลคัดกรอง)
        shortlist("failer@test.com");
        html = page("/company/jobs/" + jobId + "?tab=PENDING&screen=SHORTLIST");
        assertThat(html).contains("failer").doesNotContain("passer").contains("Shortlist (1)");

        // แท็บสถานะอื่นไม่มีผู้สมัคร = ข้อความว่าง, ค่า screen ที่ไม่รู้จัก = แสดงทั้งหมด
        assertThat(page("/company/jobs/" + jobId + "?tab=ACCEPTED&screen=PASS")).contains("ไม่มีผู้สมัครที่ตรงกับตัวกรองนี้");
        assertThat(page("/company/jobs/" + jobId + "?tab=PENDING&screen=xyz"))
                .contains("passer").contains("failer").contains("nogpa");
    }

    @Test
    void allApplicantsPageHasScreeningColumnAndFilterCombinedWithStatus() throws Exception {
        String html = page("/company/applications");
        assertThat(html).contains("ผลคัดกรอง").contains("ไม่ผ่าน 1 ข้อ").contains("ผ่านทุกเกณฑ์ (1)");

        assertThat(page("/company/applications?screen=INCOMPLETE")).contains("nogpa").doesNotContain("passer");

        // เปลี่ยนสถานะ passer เป็นผ่านการพิจารณา: แท็บ ACCEPTED + ผ่านทุกเกณฑ์ เหลือ passer คนเดียว
        setStatus("passer@test.com", ApplicationStatus.ACCEPTED);
        html = page("/company/applications?status=ACCEPTED&screen=PASS");
        assertThat(html).contains("passer").doesNotContain("failer");
        assertThat(page("/company/applications?status=PENDING&screen=PASS")).contains("ไม่มีผู้สมัครที่ตรงกับตัวกรองนี้");
    }

    // ---------- 4 ธ.ค. เหตุผลรายเกณฑ์ ----------

    @Test
    void candidatePageShowsReasonTablePerCriterion() throws Exception {
        String html = page("/company/applications/" + appOf("failer@test.com"));
        assertThat(html).contains("ผลคัดกรองตามเกณฑ์ของประกาศ")
                .contains("class=\"criteria-table\"")
                .contains("ทักษะบังคับ").contains("มีทักษะบังคับครบ 1 ทักษะ")
                .contains("GPA ขั้นต่ำ").contains("GPA 2.80 ต่ำกว่าเกณฑ์ 3.00")
                .contains("ไม่ผ่าน (ผ่าน 1 จาก 2 เกณฑ์)")
                .contains("ผลคัดกรอง: ไม่ผ่าน 1 ข้อ");

        // ประกาศที่ไม่มีเกณฑ์: ไม่มีตาราง มีลิงก์ไปตั้งเกณฑ์
        Long other = createJob("Data Intern", "Python");
        student("plain", "Python", null);
        mvc.perform(post("/student/jobs/" + other + "/apply").with(csrf()).with(user("plain@test.com").roles("STUDENT")));
        html = page("/company/applications/" + appOf("plain@test.com"));
        assertThat(html).contains("ประกาศนี้ยังไม่ได้ตั้งเกณฑ์คัดกรอง").doesNotContain("class=\"criteria-table\"")
                .contains("/company/jobs/" + other + "/criteria");
    }

    // ---------- 5 ธ.ค. Company Overview ----------

    @Test
    @SuppressWarnings("unchecked")
    void companyOverviewCountsMatchDatabase() throws Exception {
        shortlist("passer@test.com");
        setStatus("failer@test.com", ApplicationStatus.REJECTED);

        // หน้าหลัก: ไม่มีสรุปผลคัดกรองรวมแล้ว เหลือคอลัมน์ "ผ่านเกณฑ์" ต่อประกาศ
        var home = mvc.perform(get("/company/jobs").with(company)).andExpect(status().isOk()).andReturn();
        Map<String, Object> homeModel = home.getModelAndView().getModel();
        assertThat((Map<Long, Long>) homeModel.get("passByJob")).containsEntry(jobId, 1L);
        assertThat((java.util.Set<Long>) homeModel.get("criteriaJobIds")).contains(jobId);
        assertThat(home.getResponse().getContentAsString()).contains("ผ่านเกณฑ์").doesNotContain("screen-strip");

        // หน้าตำแหน่งงาน: สรุปผลคัดกรองของตำแหน่งนี้ นับทุกสถานะ (failer ถูกปฏิเสธแล้วก็ยังนับ) ตรงกับฐานข้อมูล
        var result = mvc.perform(get("/company/jobs/" + jobId).with(company)).andExpect(status().isOk()).andReturn();
        Map<String, Object> model = result.getModelAndView().getModel();
        Map<String, Long> screen = (Map<String, Long>) model.get("jobScreenCounts");
        assertThat(screen).containsEntry("PASS", 1L).containsEntry("FAIL", 1L)
                .containsEntry("INCOMPLETE", 1L).containsEntry("SHORTLIST", 1L);
        assertThat(model.get("jobTotal")).isEqualTo((int) applications.findAll().stream()
                .filter(a -> a.getJob().getId().equals(jobId)).count());
        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("ผลคัดกรองผู้สมัคร").contains("screen-strip").contains("criteria-line")
                .contains("GPA ขั้นต่ำ").contains("แก้ไขเกณฑ์");

        // ตำแหน่งที่ยังไม่ตั้งเกณฑ์: ไม่มีตัวเลข มีปุ่มไปตั้งเกณฑ์ในหน้าแก้ไขประกาศ
        Long other = createJob("Data Intern", "Python");
        String plain = page("/company/jobs/" + other);
        assertThat(plain).contains("ยังไม่ได้ตั้งเกณฑ์คัดกรองสำหรับตำแหน่งนี้").doesNotContain("class=\"screen-strip\"")
                .contains("/company/jobs/" + other + "/edit#criteria");
    }

    // ---------- ตัวช่วย ----------

    private String page(String url) throws Exception {
        return mvc.perform(get(url).with(company)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private Long appOf(String email) {
        Long studentId = users.findByEmail(email).orElseThrow().getId();
        return applications.findAll().stream().filter(a -> a.getStudent().getId().equals(studentId))
                .map(JobApplication::getId).findFirst().orElseThrow();
    }

    private void shortlist(String email) throws Exception {
        mvc.perform(post("/company/applications/" + appOf(email) + "/shortlist").with(csrf()).with(company).param("value", "true"))
                .andExpect(status().is3xxRedirection());
    }

    private void setStatus(String email, ApplicationStatus s) throws Exception {
        mvc.perform(post("/company/applications/" + appOf(email) + "/status").with(csrf()).with(company).param("status", s.name()))
                .andExpect(status().is3xxRedirection());
    }

    private Long createJob(String title, String description) throws Exception {
        String location = mvc.perform(post("/company/jobs").with(csrf()).with(company)
                        .param("title", title).param("description", description).param("action", "publish"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        return Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
    }

    private void saveCriteria(Long id, String minGpa, List<String> required) throws Exception {
        var req = post("/company/jobs/" + id + "/criteria").with(csrf()).with(company)
                .param("minMatchScore", "").param("minGpa", minGpa);
        for (String s : required) req = req.param("requiredSkills", s);
        mvc.perform(req).andExpect(redirectedUrl("/company/jobs/" + id + "/criteria"));
    }

    /** นักศึกษา (นามสกุล = name, อีเมล name@test.com) + โปรไฟล์สาขา CS + เรซูเม่ */
    private User student(String name, String resumeText, BigDecimal gpa) throws Exception {
        String email = name + "@test.com";
        User u = registration.registerStudent("นักศึกษา", name, String.format("6700%04d", ++studentNo), email, "password123");
        StudentProfile p = studentProfiles.findByUserId(u.getId()).orElseThrow();
        p.setGpa(gpa);
        p.setGpaVisible(true);
        p.setMajor(CS);
        studentProfiles.save(p);
        mvc.perform(post("/student/resume").with(csrf()).with(user(email).roles("STUDENT"))
                        .param("text", resumeText).param("action", "save"))
                .andExpect(redirectedUrl("/student/resume"));
        return u;
    }

    private void apply(String email) throws Exception {
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(user(email).roles("STUDENT")))
                .andExpect(redirectedUrl("/student/jobs/" + jobId));
    }
}
