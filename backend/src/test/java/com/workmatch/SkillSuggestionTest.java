/*
 * ==== Workmatch · Backend · เทสต์ข้อเสนอ soft skill ====
 * หน้าที่: NLP /infer -> skill_suggestions (PENDING) -> นิสิตยืนยัน/ปฏิเสธ, สิทธิ์เจ้าของ, NLP ล่ม, การลบ, หน้าเรซูเม่
 *          NlpClient เป็นตัวจำลอง (ไม่เรียก NLP จริง) ข้อความเรซูเม่ในเทสต์เป็นข้อความสมมติ
 */
package com.workmatch;

import com.workmatch.entity.Resume;
import com.workmatch.entity.ResumeSkill;
import com.workmatch.entity.SkillSuggestion;
import com.workmatch.entity.SuggestionStatus;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.InferredSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import com.workmatch.service.AdminService;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.RegistrationService;
import com.workmatch.service.ResumeService;
import com.workmatch.service.SkillReextractService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class SkillSuggestionTest {

    private static final String LEADER = "ภาวะผู้นำ";
    private static final String TEAM = "การทำงานเป็นทีม";
    private static final String TIME = "การบริหารเวลา";
    private static final String TEXT = "เป็นหัวหน้าทีมโครงงานระบบจองห้อง 5 คน ใช้ Java (ข้อความสมมติ)";

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired ResumeService resumeService;
    @Autowired SkillReextractService reextract;
    @Autowired AdminService adminService;
    @Autowired DictionaryService dictionary;
    @Autowired UserRepository users;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @Autowired SkillSuggestionRepository suggestions;
    @Autowired SkillEntryRepository skillEntries;
    @Autowired MatchRepository matches;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired JobApplicationRepository applications;
    @Autowired BookmarkRepository bookmarks;
    @Autowired CompanyProfileRepository companyProfiles;
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor alice = user("sg-alice@test.com").roles("STUDENT");
    private final RequestPostProcessor bob = user("sg-bob@test.com").roles("STUDENT");
    private User aliceUser;
    private User bobUser;

    @BeforeEach
    void setUp() {
        applications.deleteAll();
        bookmarks.deleteAll();
        matches.deleteAll();
        suggestions.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        users.deleteAll();
        for (String[] s : new String[][] {{"Java", "programming"}, {LEADER, "soft"}, {TEAM, "soft"}, {TIME, "soft"}}) {
            if (dictionary.resolve(s[0]).isEmpty()) dictionary.addSkill(s[0], s[1]);
        }
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีมโครงงานระบบจองห้อง 5 คน"),
                new InferredSkill(TEAM, "soft", "T2", "เป็นหัวหน้าทีมโครงงานระบบจองห้อง 5 คน")));
        when(nlpClient.match(anyList(), anyList(), any())).thenReturn(new MatchResult(70.0, 70.0, List.of("Java"), List.of()));
        aliceUser = registration.register("อลิซ ทดสอบ", "sg-alice@test.com", "password123", "STUDENT");
        bobUser = registration.register("บ็อบ ทดสอบ", "sg-bob@test.com", "password123", "STUDENT");
    }

    private Resume save(User u, String text) throws Exception {
        mvc.perform(post("/student/resume").with(csrf()).with(u == aliceUser ? alice : bob).param("text", text))
                .andExpect(redirectedUrl("/student/resume"));
        return resumes.findByUserId(u.getId()).orElseThrow();
    }

    private List<SkillSuggestion> of(Resume r, SuggestionStatus status) {
        return suggestions.findByResumeIdAndStatusOrderByIdAsc(r.getId(), status);
    }

    private List<String> names(List<SkillSuggestion> list) {
        return list.stream().map(SkillSuggestion::getSkillName).toList();
    }

    private String page(RequestPostProcessor as) throws Exception {
        return mvc.perform(get("/student/resume").with(as)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void savingResumeCallsInferAndStoresPendingSuggestionsThatDoNotCount() throws Exception {
        Resume r = save(aliceUser, TEXT);
        verify(nlpClient).infer(TEXT);
        List<SkillSuggestion> pending = of(r, SuggestionStatus.PENDING);
        assertThat(names(pending)).containsExactly(LEADER, TEAM);
        assertThat(pending.get(0).getRuleId()).isEqualTo("L1");
        assertThat(pending.get(0).getEvidenceSentence()).isEqualTo("เป็นหัวหน้าทีมโครงงานระบบจองห้อง 5 คน");
        assertThat(pending.get(0).getCreatedAt()).isNotNull();
        assertThat(pending.get(0).getDecidedAt()).isNull();
        // ยังไม่เข้าทักษะของเรซูเม่ (ไม่นับในคะแนน)
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).containsExactly("Java");
    }

    @Test
    void savingAgainReplacesPendingButKeepsDecisions() throws Exception {
        Resume r = save(aliceUser, TEXT);
        Long teamId = of(r, SuggestionStatus.PENDING).get(1).getId();
        mvc.perform(post("/student/resume/suggestions/" + teamId + "/dismiss").with(csrf()).with(alice));

        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(TIME, "soft", "M1", "ส่งงานก่อนกำหนดทุกครั้ง"),
                new InferredSkill(TEAM, "soft", "T1", "ทำงานร่วมกับเพื่อน")));
        save(aliceUser, TEXT + "\nส่งงานก่อนกำหนดทุกครั้ง");
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TIME); // ผู้นำ (PENDING เก่า) ถูกแทน ทีมถูกปฏิเสธแล้ว
        assertThat(names(of(r, SuggestionStatus.DISMISSED))).containsExactly(TEAM);
    }

    @Test
    void doesNotSuggestSkillsAlreadyExtractedConfirmedOrDismissed() throws Exception {
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(
                new ExtractedSkill("Java", "programming"), new ExtractedSkill(LEADER, "soft")));
        Resume r = save(aliceUser, TEXT);
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TEAM); // ผู้นำสกัดตรงได้แล้ว

        Long teamId = of(r, SuggestionStatus.PENDING).get(0).getId();
        mvc.perform(post("/student/resume/suggestions/" + teamId + "/confirm").with(csrf()).with(alice));
        when(nlpClient.infer(anyString())).thenReturn(List.of(new InferredSkill(TEAM, "soft", "T1", "ทำงานร่วมกับเพื่อน"),
                new InferredSkill(TIME, "soft", "M1", "ตรงเวลา")));
        save(aliceUser, TEXT);
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TIME); // ทีมยืนยันแล้ว ไม่เสนอซ้ำ
        Long timeId = of(r, SuggestionStatus.PENDING).get(0).getId();
        mvc.perform(post("/student/resume/suggestions/" + timeId + "/dismiss").with(csrf()).with(alice));
        save(aliceUser, TEXT);
        assertThat(of(r, SuggestionStatus.PENDING)).isEmpty(); // บริหารเวลาถูกปฏิเสธ ไม่กลับมา
    }

    @Test
    void confirmingAddsTheSkillThroughTheManualPathAndRecalculatesScores() throws Exception {
        Resume r = save(aliceUser, TEXT);
        Long leaderId = of(r, SuggestionStatus.PENDING).get(0).getId();
        clearInvocations(nlpClient);

        mvc.perform(post("/student/resume/suggestions/" + leaderId + "/confirm").with(csrf()).with(alice))
                .andExpect(redirectedUrl("/student/resume"))
                .andExpect(flash().attribute("message", "ยืนยันแล้ว เพิ่มทักษะเข้าเรซูเม่และนับในคะแนนจับคู่"));

        ResumeSkill added = resumeSkills.findByResumeId(r.getId()).stream()
                .filter(s -> s.getSkillName().equals(LEADER)).findFirst().orElseThrow();
        assertThat(added.isManual()).isTrue();      // เส้นทางเดียวกับเพิ่มเอง: สกัดใหม่ทั้งหมดแล้วยังอยู่
        assertThat(added.getCategory()).isEqualTo("soft");
        SkillSuggestion s = suggestions.findById(leaderId).orElseThrow();
        assertThat(s.getStatus()).isEqualTo(SuggestionStatus.CONFIRMED);
        assertThat(s.getDecidedAt()).isNotNull();
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TEAM);
        // คำนวณคะแนนใหม่ผ่านเส้นทางเดิม: ถ้ามีประกาศงานเปิดอยู่ ทักษะใหม่ถูกส่งไปคิดคะแนน
        Long jobId = openJob();
        clearInvocations(nlpClient);
        Long teamId = of(r, SuggestionStatus.PENDING).get(0).getId();
        mvc.perform(post("/student/resume/suggestions/" + teamId + "/confirm").with(csrf()).with(alice));
        verify(nlpClient, atLeastOnce()).match(argThat(l -> l.contains(LEADER) && l.contains(TEAM)), anyList(), any());
        assertThat(matches.findAll()).anyMatch(m -> m.getJob().getId().equals(jobId) && m.getResume().getId().equals(r.getId()));
    }

    private Long openJob() throws Exception {
        User company = registration.register("บริษัท ข้อเสนอ", "sg-co@test.com", "password123", "COMPANY");
        TestCompanies.approve(companyProfiles, company);
        mvc.perform(post("/company/jobs").with(csrf()).with(user("sg-co@test.com").roles("COMPANY"))
                .param("title", "ตำแหน่งทดสอบข้อเสนอ").param("description", "ใช้ Java"));
        return jobs.findByCompanyId(company.getId()).get(0).getId();
    }

    @Test
    void dismissedSuggestionNeverComesBackAndAddsNoSkill() throws Exception {
        Resume r = save(aliceUser, TEXT);
        Long leaderId = of(r, SuggestionStatus.PENDING).get(0).getId();
        mvc.perform(post("/student/resume/suggestions/" + leaderId + "/dismiss").with(csrf()).with(alice))
                .andExpect(flash().attribute("message", "รับทราบ จะไม่เสนอ " + LEADER + " อีก"));
        assertThat(suggestions.findById(leaderId).orElseThrow().getStatus()).isEqualTo(SuggestionStatus.DISMISSED);
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).doesNotContain(LEADER);
        save(aliceUser, TEXT);
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TEAM);
        // ยืนยัน/ปฏิเสธซ้ำไม่ได้
        mvc.perform(post("/student/resume/suggestions/" + leaderId + "/confirm").with(csrf()).with(alice))
                .andExpect(flash().attribute("error", "ไม่พบข้อเสนอนี้ หรือข้อเสนอถูกจัดการไปแล้ว"));
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).doesNotContain(LEADER);
    }

    @Test
    void anotherStudentCannotConfirmOrDismissSomeoneElsesSuggestion() throws Exception {
        Resume r = save(aliceUser, TEXT);
        save(bobUser, "ใช้ Java ทำเว็บ (ข้อความสมมติ)");
        Long aliceSuggestion = of(r, SuggestionStatus.PENDING).get(0).getId();
        for (String action : List.of("confirm", "dismiss")) {
            mvc.perform(post("/student/resume/suggestions/" + aliceSuggestion + "/" + action).with(csrf()).with(bob))
                    .andExpect(redirectedUrl("/student/resume"))
                    .andExpect(flash().attribute("error", "ไม่พบข้อเสนอนี้ หรือข้อเสนอถูกจัดการไปแล้ว"));
        }
        assertThat(suggestions.findById(aliceSuggestion).orElseThrow().getStatus()).isEqualTo(SuggestionStatus.PENDING);
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).containsExactly("Java");
        Resume bobResume = resumes.findByUserId(bobUser.getId()).orElseThrow();
        assertThat(resumeSkills.findByResumeId(bobResume.getId())).extracting(ResumeSkill::getSkillName).doesNotContain(LEADER);
        // ไม่มี CSRF token = ไม่ทำงาน, บทบาทบริษัทเข้าไม่ได้
        int noCsrf = mvc.perform(post("/student/resume/suggestions/" + aliceSuggestion + "/confirm").with(alice))
                .andReturn().getResponse().getStatus();
        assertThat(noCsrf).isNotEqualTo(200);
        int company = mvc.perform(post("/student/resume/suggestions/" + aliceSuggestion + "/confirm").with(csrf())
                .with(user("x@test.com").roles("COMPANY"))).andReturn().getResponse().getStatus();
        assertThat(company).isIn(302, 403);
        assertThat(suggestions.findById(aliceSuggestion).orElseThrow().getStatus()).isEqualTo(SuggestionStatus.PENDING);
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).containsExactly("Java");
    }

    @Test
    void resumeStillSavesWhenInferFails() throws Exception {
        when(nlpClient.infer(anyString())).thenThrow(new RuntimeException("NLP down"));
        Resume r = save(aliceUser, TEXT);
        assertThat(r.getRawText()).isEqualTo(TEXT);
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).containsExactly("Java");
        assertThat(suggestions.findByResumeId(r.getId())).isEmpty();

        doReturn(List.of()).when(nlpClient).infer(anyString()); // แบบที่ NlpClient คืนเมื่อ NLP ล่มจริง
        save(aliceUser, TEXT + " ใหม่");
        assertThat(resumes.findByUserId(aliceUser.getId()).orElseThrow().getRawText()).endsWith("ใหม่");
    }

    @Test
    void realNlpClientReturnsEmptyWhenServiceIsDownOrSwitchedOff() {
        NlpClient down = new NlpClient("http://127.0.0.1:1");
        assertThat(down.infer("เป็นหัวหน้าทีม")).isEmpty();
        assertThat(down.infer("  ")).isEmpty();
        NlpClient off = new NlpClient("http://127.0.0.1:1");
        ReflectionTestUtils.setField(off, "inferSwitch", "0");
        assertThat(off.infer("เป็นหัวหน้าทีม")).isEmpty();
    }

    @Test
    void deletingResumeOrUserDeletesSuggestions() throws Exception {
        Resume r = save(aliceUser, TEXT);
        Long dismissed = of(r, SuggestionStatus.PENDING).get(1).getId();
        mvc.perform(post("/student/resume/suggestions/" + dismissed + "/dismiss").with(csrf()).with(alice));
        assertThat(suggestions.findByResumeId(r.getId())).hasSize(2);
        mvc.perform(post("/student/resume/delete").with(csrf()).with(alice)).andExpect(redirectedUrl("/student/resume"));
        assertThat(resumes.findById(r.getId())).isEmpty();
        assertThat(suggestions.findByResumeId(r.getId())).isEmpty();
        assertThat(suggestions.count()).isZero();

        Resume b = save(bobUser, TEXT);
        assertThat(suggestions.findByResumeId(b.getId())).hasSize(2);
        User admin = registration.createAdmin("ผู้ดูแล ข้อเสนอ", "sg-admin@test.com", "password123");
        adminService.deleteUser(bobUser.getId(), admin);
        assertThat(users.findById(bobUser.getId())).isEmpty();
        assertThat(suggestions.findByResumeId(b.getId())).isEmpty();
        assertThat(suggestions.count()).isZero();
    }

    @Test
    void adminReextractRefreshesPendingButNeverConfirms() throws Exception {
        Resume r = save(aliceUser, TEXT);
        when(nlpClient.infer(anyString())).thenReturn(List.of(new InferredSkill(TIME, "soft", "M1", "ตรงเวลา")));
        reextract.reextractAll();
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(TIME);
        assertThat(of(r, SuggestionStatus.CONFIRMED)).isEmpty();
        assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).containsExactly("Java");
    }

    @Test
    void resumePageShowsCardOnlyWhenThereAreSuggestions() throws Exception {
        assertThat(page(alice)).doesNotContain("ทักษะที่ระบบคิดว่าคุณอาจมี");
        when(nlpClient.infer(anyString())).thenReturn(List.of());
        save(aliceUser, TEXT);
        assertThat(page(alice)).doesNotContain("ทักษะที่ระบบคิดว่าคุณอาจมี");

        when(nlpClient.infer(anyString())).thenReturn(List.of(new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีม <b>โครงงาน</b>")));
        Resume r = save(aliceUser, TEXT);
        Long id = of(r, SuggestionStatus.PENDING).get(0).getId();
        String html = page(alice);
        assertThat(html).contains("ทักษะที่ระบบคิดว่าคุณอาจมี").contains("ยังไม่นับในคะแนนจนกว่าคุณจะยืนยัน")
                .contains(LEADER).contains("<mark>เป็นหัวหน้าทีม &lt;b&gt;โครงงาน&lt;/b&gt;</mark>")
                .contains("action=\"/student/resume/suggestions/" + id + "/confirm\"")
                .contains("action=\"/student/resume/suggestions/" + id + "/dismiss\"")
                .contains(">ยืนยัน</button>").contains(">ไม่ใช่</button>");
        String form = html.substring(html.indexOf("/suggestions/" + id + "/confirm"));
        assertThat(form.substring(0, 400)).contains("name=\"_csrf\"");
        assertThat(page(bob)).doesNotContain("ทักษะที่ระบบคิดว่าคุณอาจมี");
    }

    @Test
    void skillsMissingFromTheActiveDictionaryAreNeitherStoredNorShown() throws Exception {
        String unknown = "ทักษะที่ไม่มีในพจนานุกรม";
        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีม"),
                new InferredSkill(unknown, "soft", "X1", "ประโยคสมมติ"),
                new InferredSkill(TIME, "soft", "M1", "ส่งงานตรงเวลา")));
        Resume r = save(aliceUser, TEXT);
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(LEADER, TIME); // ไม่มีในพจนานุกรม = ไม่บันทึก

        // ปิดใช้งานทักษะหลังสร้างข้อเสนอ: การ์ดไม่แสดง ปุ่มยืนยันไม่ทำงาน (แจ้งว่าไม่พบ ไม่ใช่ error ของพจนานุกรม)
        Long timeId = of(r, SuggestionStatus.PENDING).get(1).getId();
        var entry = skillEntries.findByNameIgnoreCase(TIME).orElseThrow();
        dictionary.toggleSkill(entry.getId());
        try {
            String html = page(alice);
            assertThat(html).contains(LEADER).doesNotContain("/suggestions/" + timeId + "/");
            mvc.perform(post("/student/resume/suggestions/" + timeId + "/confirm").with(csrf()).with(alice))
                    .andExpect(flash().attribute("error", "ไม่พบข้อเสนอนี้ หรือข้อเสนอถูกจัดการไปแล้ว"));
            assertThat(resumeSkills.findByResumeId(r.getId())).extracting(ResumeSkill::getSkillName).doesNotContain(TIME);
            save(aliceUser, TEXT); // สร้างใหม่ตอนทักษะปิดอยู่: ไม่บันทึก
            assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(LEADER);
        } finally {
            dictionary.toggleSkill(entry.getId());
        }
        save(aliceUser, TEXT); // เปิดใช้งานกลับ: เสนอได้อีก
        assertThat(names(of(r, SuggestionStatus.PENDING))).containsExactly(LEADER, TIME);
    }

    @Test
    void evidenceIsTrimmedTo120Characters() {
        String longSentence = "ก".repeat(300);
        SkillSuggestion s = new SkillSuggestion(null, LEADER, "L1", longSentence);
        assertThat(s.getEvidenceSentence()).hasSize(120).endsWith("…");
        assertThat(SkillSuggestion.trimEvidence("  สั้น   ๆ  ")).isEqualTo("สั้น ๆ");
    }
}
