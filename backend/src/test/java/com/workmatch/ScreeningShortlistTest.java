/*
 * ==== Workmatch · Backend · ทดสอบ (JUnit) ====
 * ทดสอบ: แผนวันที่ 2–3 ธ.ค. (โมดูล 4 ฝั่ง Backend)
 *   2 ธ.ค. เอนจินคัดกรอง (ScreeningService): ผ่าน / ไม่ผ่าน / ข้อมูลไม่ครบ / ไม่มีเกณฑ์ พร้อมเหตุผลรายเกณฑ์
 *   3 ธ.ค. Shortlist: บริษัทเพิ่ม/นำออก, บริษัทอื่นทำไม่ได้, ไม่เปลี่ยนสถานะใบสมัคร, ส่งออกใน CSV
 * รัน: cd backend แล้ว mvnw test (H2 + NLP จำลอง ไม่ต้องเปิด MySQL/NLP)
 */
package com.workmatch;

import com.workmatch.dto.Screening.Criterion;
import com.workmatch.dto.Screening.CriterionResult;
import com.workmatch.dto.Screening.Outcome;
import com.workmatch.dto.Screening.Result;
import com.workmatch.entity.ApplicationStatus;
import com.workmatch.entity.Job;
import com.workmatch.entity.JobApplication;
import com.workmatch.entity.StudentProfile;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import com.workmatch.service.RegistrationService;
import com.workmatch.service.ScreeningService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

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
class ScreeningShortlistTest {

    private static final List<String> KNOWN = List.of("Java", "Python", "SQL", "Docker", "Git");
    private static final String CS = "วิทยาการคอมพิวเตอร์";
    private static final String SE = "วิศวกรรมซอฟต์แวร์";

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
    @Autowired ScreeningService screening;
    @MockBean NlpClient nlpClient;

    private int studentNo = 0;

    @BeforeEach
    void setUp() {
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
        // คะแนน = ทักษะที่ตรง ÷ ทักษะที่งานต้องการ × 100
        when(nlpClient.match(anyList(), anyList(), any())).thenAnswer(inv -> {
            List<String> have = inv.getArgument(0);
            List<String> need = inv.getArgument(1);
            List<String> matched = new ArrayList<>(), missing = new ArrayList<>();
            for (String s : need) (have.contains(s) ? matched : missing).add(s);
            double score = need.isEmpty() ? 0 : Math.round(matched.size() * 1000.0 / need.size()) / 10.0;
            return new MatchResult(score, score, matched, missing);
        });
        when(nlpClient.isHealthy()).thenReturn(true);
    }

    // ---------- 2 ธ.ค. เอนจินคัดกรอง ----------

    @Test
    void engineGivesPassFailIncompleteWithReasonsPerCriterion() throws Exception {
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        Long jobId = createJob("Backend Intern", "Java SQL Docker");
        saveCriteria(jobId, "50", "2.5", List.of(CS), List.of("Java", "SQL"));

        // ผ่านทุกเกณฑ์: คะแนน 100, มี Java+SQL, GPA 3.20, สาขาตรง
        User pass = student("pass@test.com", "Java SQL Docker", new BigDecimal("3.20"), true, CS);
        // ไม่ผ่าน: คะแนน 33.3, ขาด SQL, GPA 2.00, สาขาไม่อยู่ในรายการ
        User fail = student("fail@test.com", "Java", new BigDecimal("2.00"), true, SE);
        // ข้อมูลไม่ครบ: คะแนน/ทักษะผ่าน แต่ไม่ได้กรอก GPA และสาขา
        User missing = student("missing@test.com", "Java SQL", null, false, null);
        // GPA ซ่อนไว้ (ไม่ยินยอม): ไม่ตัดสินจาก GPA ที่ซ่อน = ข้อมูลไม่ครบ
        User hidden = student("hidden@test.com", "Java SQL Docker", new BigDecimal("3.90"), false, CS);
        // ยังไม่มีเรซูเม่: คะแนนและทักษะบังคับ = ข้อมูลไม่ครบ
        User noResume = student("noresume@test.com", null, new BigDecimal("3.00"), true, CS);

        Job job = jobs.findById(jobId).orElseThrow();

        Result r = screening.evaluate(job, pass);
        assertThat(r.overall()).isEqualTo(Outcome.PASS);
        assertThat(r.items()).extracting(CriterionResult::criterion).containsExactly(
                Criterion.MIN_MATCH_SCORE, Criterion.REQUIRED_SKILLS, Criterion.MIN_GPA, Criterion.MAJOR);
        assertThat(r.summary()).isEqualTo("ผ่าน (ผ่าน 4 จาก 4 เกณฑ์)");
        assertThat(reasons(r).get(Criterion.MIN_MATCH_SCORE)).isEqualTo("คะแนน 100% ถึงเกณฑ์ 50%");

        r = screening.evaluate(job, fail);
        assertThat(r.overall()).isEqualTo(Outcome.FAIL);
        assertThat(r.items()).allMatch(i -> i.outcome() == Outcome.FAIL);
        Map<Criterion, String> why = reasons(r);
        assertThat(why.get(Criterion.MIN_MATCH_SCORE)).isEqualTo("คะแนน 33.3% ต่ำกว่าเกณฑ์ 50%");
        assertThat(why.get(Criterion.REQUIRED_SKILLS)).isEqualTo("ขาดทักษะบังคับ 1 จาก 2: SQL");
        assertThat(why.get(Criterion.MIN_GPA)).isEqualTo("GPA 2.00 ต่ำกว่าเกณฑ์ 2.50");
        assertThat(why.get(Criterion.MAJOR)).contains(SE).contains("ไม่อยู่ในสาขาที่รับ");

        r = screening.evaluate(job, missing);
        assertThat(r.overall()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(outcomes(r)).containsEntry(Criterion.MIN_MATCH_SCORE, Outcome.PASS)
                .containsEntry(Criterion.REQUIRED_SKILLS, Outcome.PASS)
                .containsEntry(Criterion.MIN_GPA, Outcome.INCOMPLETE)
                .containsEntry(Criterion.MAJOR, Outcome.INCOMPLETE);

        r = screening.evaluate(job, hidden);
        assertThat(r.overall()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(reasons(r).get(Criterion.MIN_GPA)).contains("ไม่ได้เปิดเผย GPA").doesNotContain("3.90");

        r = screening.evaluate(job, noResume);
        assertThat(r.overall()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(outcomes(r)).containsEntry(Criterion.MIN_MATCH_SCORE, Outcome.INCOMPLETE)
                .containsEntry(Criterion.REQUIRED_SKILLS, Outcome.INCOMPLETE)
                .containsEntry(Criterion.MIN_GPA, Outcome.PASS);

        // "ไม่ผ่าน" สำคัญกว่า "ข้อมูลไม่ครบ": ขาดทักษะบังคับ + ไม่ได้กรอก GPA = ไม่ผ่าน
        User mixed = student("mixed@test.com", "Java Docker", null, false, CS);
        assertThat(screening.evaluate(job, mixed).overall()).isEqualTo(Outcome.FAIL);
    }

    @Test
    void coopPeriodMustCoverCompanyPeriodAndBothDatesAreRequired() throws Exception {
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        Long jobId = createJob("Backend Intern", "Java SQL");
        var co = user("a@co.com").roles("COMPANY");
        // กรอกวันเดียว หรือวันสิ้นสุดก่อนวันเริ่ม = ไม่บันทึก
        mvc.perform(post("/company/jobs/" + jobId + "/criteria").with(csrf()).with(co).param("coopStart", "2027-06-01"))
                .andExpect(status().isOk()).andExpect(model().attribute("error",
                        "กรุณากรอกช่วงฝึกสหกิจให้ครบทั้งวันเริ่มและวันสิ้นสุด หรือเว้นว่างทั้งคู่"));
        mvc.perform(post("/company/jobs/" + jobId + "/criteria").with(csrf()).with(co)
                        .param("coopStart", "2027-09-30").param("coopEnd", "2027-06-01"))
                .andExpect(model().attribute("error", "วันสิ้นสุดฝึกสหกิจต้องอยู่หลังวันเริ่ม"));
        mvc.perform(post("/company/jobs/" + jobId + "/criteria").with(csrf()).with(co)
                        .param("coopStart", "2027-06-01").param("coopEnd", "2027-09-30"))
                .andExpect(redirectedUrl("/company/jobs/" + jobId + "/criteria"));

        User cover = coopStudent("cover@test.com", LocalDate.of(2027, 5, 15), LocalDate.of(2027, 10, 15));
        User exact = coopStudent("exact@test.com", LocalDate.of(2027, 6, 1), LocalDate.of(2027, 9, 30));
        User late = coopStudent("late@test.com", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 10, 31));
        User none = student("none@test.com", "Java", null, false, null);
        Job job = jobs.findById(jobId).orElseThrow();

        Result r = screening.evaluate(job, cover);
        assertThat(r.items()).extracting(CriterionResult::criterion).containsExactly(Criterion.COOP_PERIOD);
        assertThat(r.overall()).isEqualTo(Outcome.PASS);
        assertThat(reasons(r).get(Criterion.COOP_PERIOD)).contains("ครอบคลุมช่วง");
        assertThat(screening.evaluate(job, exact).overall()).isEqualTo(Outcome.PASS);
        r = screening.evaluate(job, late);
        assertThat(r.overall()).isEqualTo(Outcome.FAIL);
        assertThat(reasons(r).get(Criterion.COOP_PERIOD)).contains("ไม่ครอบคลุมช่วง");
        r = screening.evaluate(job, none);
        assertThat(r.overall()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(reasons(r).get(Criterion.COOP_PERIOD)).contains("ยังไม่ได้กรอกช่วงที่ฝึกสหกิจได้");

        // นักศึกษาเห็นช่วงฝึกสหกิจในหน้ารายละเอียดงานก่อนสมัคร
        assertThat(mvc.perform(get("/student/jobs/" + jobId).with(user("none@test.com").roles("STUDENT")))
                .andReturn().getResponse().getContentAsString()).contains("ช่วงฝึกสหกิจ");
    }

    private User coopStudent(String email, LocalDate from, LocalDate to) throws Exception {
        User u = student(email, "Java", null, false, null);
        StudentProfile p = studentProfiles.findByUserId(u.getId()).orElseThrow();
        p.setCoopStart(from);
        p.setCoopEnd(to);
        studentProfiles.save(p);
        return u;
    }

    @Test
    void jobWithoutCriteriaHasNoCriteriaResultAndBlankCriteriaAreSkipped() throws Exception {
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        Long jobId = createJob("Backend Intern", "Java SQL");
        User s = student("s@test.com", "Java", null, false, null);
        Job job = jobs.findById(jobId).orElseThrow();

        Result r = screening.evaluate(job, s);
        assertThat(r.overall()).isEqualTo(Outcome.NO_CRITERIA);
        assertThat(r.items()).isEmpty();
        assertThat(r.summary()).isEqualTo("ไม่มีเกณฑ์");

        // ตั้งเฉพาะทักษะบังคับ: ตรวจข้อเดียว ข้ออื่นไม่ตรวจ
        saveCriteria(jobId, "", "", List.of(), List.of("Java"));
        r = screening.evaluate(job, s);
        assertThat(r.overall()).isEqualTo(Outcome.PASS);
        assertThat(r.items()).extracting(CriterionResult::criterion).containsExactly(Criterion.REQUIRED_SKILLS);
    }

    @Test
    void applicantListAndCandidatePageCarryScreeningResult() throws Exception {
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        Long jobId = createJob("Backend Intern", "Java SQL");
        saveCriteria(jobId, "", "3.0", List.of(), List.of());
        student("low@test.com", "Java SQL", new BigDecimal("2.50"), true, CS);
        apply("low@test.com", jobId);

        var model = mvc.perform(get("/company/jobs/" + jobId).with(user("a@co.com").roles("COMPANY")))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel();
        String all = model.values().toString();
        assertThat(all).contains("FAIL").contains("GPA 2.50 ต่ำกว่าเกณฑ์ 3.00");

        Long appId = applications.findAll().get(0).getId();
        var c = (com.workmatch.dto.Views.CandidateDetail) mvc.perform(get("/company/applications/" + appId)
                        .with(user("a@co.com").roles("COMPANY")))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel().get("c");
        assertThat(c.screening().overall()).isEqualTo(Outcome.FAIL);
        assertThat(c.shortlisted()).isFalse();
    }

    // ---------- 3 ธ.ค. Shortlist ----------

    @Test
    void companyAddsAndRemovesShortlistWithoutChangingStatus() throws Exception {
        registration.register("บริษัท ก", "a@co.com", "password123", "COMPANY");
        registration.register("บริษัท ข", "b@co.com", "password123", "COMPANY");
        Long jobId = createJob("Backend Intern", "Java SQL");
        student("s@test.com", "Java SQL", new BigDecimal("3.00"), true, CS);
        apply("s@test.com", jobId);
        Long appId = applications.findAll().get(0).getId();
        var co = user("a@co.com").roles("COMPANY");

        // หน้ารายละเอียดมีปุ่มเพิ่มเข้า Shortlist
        assertThat(mvc.perform(get("/company/applications/" + appId).with(co)).andReturn().getResponse().getContentAsString())
                .contains("action=\"/company/applications/" + appId + "/shortlist\"").contains("เพิ่มเข้า Shortlist");

        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(csrf()).with(co).param("value", "true"))
                .andExpect(redirectedUrl("/company/applications/" + appId))
                .andExpect(flash().attribute("message", "เพิ่มผู้สมัครเข้า Shortlist แล้ว"));
        JobApplication a = applications.findById(appId).orElseThrow();
        assertThat(a.isShortlisted()).isTrue();
        assertThat(a.getShortlistedAt()).isNotNull();
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.PENDING); // สถานะไม่เปลี่ยน
        var firstTime = a.getShortlistedAt();

        // เพิ่มซ้ำ: ไม่เปลี่ยนเวลาเดิม
        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(csrf()).with(co).param("value", "true"))
                .andExpect(flash().attribute("message", "ผู้สมัครอยู่ใน Shortlist อยู่แล้ว"));
        assertThat(applications.findById(appId).orElseThrow().getShortlistedAt()).isEqualTo(firstTime);

        // หน้ารายละเอียดเปลี่ยนเป็นปุ่มนำออก, CSV มีคอลัมน์ผลคัดกรองและ Shortlist
        assertThat(mvc.perform(get("/company/applications/" + appId).with(co)).andReturn().getResponse().getContentAsString())
                .contains("นำออกจาก Shortlist").contains("อยู่ใน Shortlist ตั้งแต่");
        String csv = mvc.perform(get("/company/jobs/" + jobId + "/applicants.csv").with(co))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("ผลคัดกรอง,Shortlist").contains("\"ไม่มีเกณฑ์\",ใช่,");

        // การบันทึกเกณฑ์ไม่เปลี่ยน Shortlist (UC-32 Postconditions)
        saveCriteria(jobId, "90", "", List.of(), List.of());
        assertThat(applications.findById(appId).orElseThrow().isShortlisted()).isTrue();

        // นำออก
        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(csrf()).with(co).param("value", "false"))
                .andExpect(flash().attribute("message", "นำผู้สมัครออกจาก Shortlist แล้ว"));
        a = applications.findById(appId).orElseThrow();
        assertThat(a.isShortlisted()).isFalse();
        assertThat(a.getShortlistedAt()).isNull();

        // บริษัทอื่น = 404, นักศึกษา = 403, ไม่มี CSRF = 403
        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(csrf()).with(user("b@co.com").roles("COMPANY")))
                .andExpect(status().isNotFound());
        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(csrf()).with(user("s@test.com").roles("STUDENT")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/company/applications/" + appId + "/shortlist").with(co))
                .andExpect(status().isForbidden());
        assertThat(applications.findById(appId).orElseThrow().isShortlisted()).isFalse();
    }

    // ---------- ตัวช่วย ----------

    private static Map<Criterion, String> reasons(Result r) {
        return r.items().stream().collect(Collectors.toMap(CriterionResult::criterion, CriterionResult::reason));
    }

    private static Map<Criterion, Outcome> outcomes(Result r) {
        return r.items().stream().collect(Collectors.toMap(CriterionResult::criterion, CriterionResult::outcome));
    }

    private Long createJob(String title, String description) throws Exception {
        String location = mvc.perform(post("/company/jobs").with(csrf()).with(user("a@co.com").roles("COMPANY"))
                        .param("title", title).param("description", description).param("action", "publish"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        return Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
    }

    private void saveCriteria(Long jobId, String minScore, String minGpa, List<String> majors, List<String> required) throws Exception {
        var req = post("/company/jobs/" + jobId + "/criteria").with(csrf()).with(user("a@co.com").roles("COMPANY"))
                .param("minMatchScore", minScore).param("minGpa", minGpa);
        for (String m : majors) req = req.param("requiredMajor", m);
        for (String s : required) req = req.param("requiredSkills", s);
        mvc.perform(req).andExpect(redirectedUrl("/company/jobs/" + jobId + "/criteria"));
    }

    /** สร้างนักศึกษา + โปรไฟล์ + เรซูเม่ (resumeText = null คือยังไม่มีเรซูเม่) */
    private User student(String email, String resumeText, BigDecimal gpa, boolean gpaVisible, String major) throws Exception {
        User u = registration.registerStudent("นักศึกษา", email.substring(0, email.indexOf('@')), String.format("6600%04d", ++studentNo), email, "password123");
        StudentProfile p = studentProfiles.findByUserId(u.getId()).orElseThrow();
        p.setGpa(gpa);
        p.setGpaVisible(gpaVisible);
        p.setMajor(major);
        studentProfiles.save(p);
        if (resumeText != null) {
            mvc.perform(post("/student/resume").with(csrf()).with(user(email).roles("STUDENT"))
                            .param("text", resumeText).param("action", "save"))
                    .andExpect(redirectedUrl("/student/resume"));
        }
        return u;
    }

    private void apply(String email, Long jobId) throws Exception {
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(user(email).roles("STUDENT")))
                .andExpect(redirectedUrl("/student/jobs/" + jobId));
    }
}
