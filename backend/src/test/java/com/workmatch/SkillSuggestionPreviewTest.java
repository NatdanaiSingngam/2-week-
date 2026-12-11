/*
 * ==== Workmatch · Backend · เทสต์ตัวอย่างข้อเสนอ soft skill ตอนกด "คำนวณทักษะ" ====
 * หน้าที่: preview เรียก /infer แล้วแสดงการ์ดตัวอย่าง (ปุ่มปิด) โดยไม่เขียน skill_suggestions/เรซูเม่,
 *          NLP ล่ม/ปิด = preview ทำงานตามเดิม ไม่มีการ์ด ไม่มี error,
 *          ตัวกรองเดียวกับตอนบันทึก (ทักษะที่มีแล้ว/ปิดใช้งาน/เคยปฏิเสธ ไม่ถูกเสนอ)
 *          NlpClient เป็นตัวจำลอง ข้อความเรซูเม่ในเทสต์เป็นข้อความสมมติ
 */
package com.workmatch;

import com.workmatch.entity.Resume;
import com.workmatch.entity.SkillSuggestion;
import com.workmatch.entity.SuggestionStatus;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.InferredSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.RegistrationService;
import com.workmatch.service.SkillSuggestionRefresher.PreviewSuggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class SkillSuggestionPreviewTest {

    private static final String LEADER = "ภาวะผู้นำ";
    private static final String TEAM = "การทำงานเป็นทีม";
    private static final String TIME = "การบริหารเวลา";
    private static final String SAVED_TEXT = "เป็นหัวหน้าทีมโครงงาน 5 คน ใช้ Java (ข้อความสมมติ ฉบับบันทึก)";
    private static final String DRAFT_TEXT = "ไล่ log หาสาเหตุแล้วแก้บั๊ก ใช้ Java (ข้อความสมมติ ฉบับร่าง)";

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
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
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor alice = user("pv-alice@test.com").roles("STUDENT");
    private User aliceUser;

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
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีมโครงงาน 5 คน"),
                new InferredSkill(TIME, "soft", "M1", "ส่งงานตรงเวลา")));
        when(nlpClient.match(anyList(), anyList(), any())).thenReturn(new MatchResult(70.0, 70.0, List.of("Java"), List.of()));
        aliceUser = registration.register("อลิซ ทดสอบ", "pv-alice@test.com", "password123", "STUDENT");
    }

    private MvcResult preview(String text) throws Exception {
        return mvc.perform(post("/student/resume").with(csrf()).with(alice).param("text", text).param("action", "preview"))
                .andExpect(status().isOk())
                .andExpect(view().name("student/resume"))
                .andExpect(model().attributeDoesNotExist("error"))
                .andReturn();
    }

    @SuppressWarnings("unchecked")
    private List<String> previewNames(MvcResult r) {
        Object v = r.getModelAndView().getModel().get("previewSuggestions");
        return ((List<PreviewSuggestion>) v).stream().map(PreviewSuggestion::skillName).toList();
    }

    private Resume save(String text) throws Exception {
        mvc.perform(post("/student/resume").with(csrf()).with(alice).param("text", text).param("action", "save"))
                .andExpect(redirectedUrl("/student/resume"));
        return resumes.findByUserId(aliceUser.getId()).orElseThrow();
    }

    @Test
    void previewShowsDisabledSuggestionCardAndWritesNothing() throws Exception {
        // ยังไม่มีเรซูเม่: preview แสดงการ์ดตัวอย่าง แต่ไม่สร้างเรซูเม่และไม่มีแถว skill_suggestions
        MvcResult r = preview(DRAFT_TEXT);
        assertThat(previewNames(r)).containsExactly(LEADER, TIME);
        String html = r.getResponse().getContentAsString();
        assertThat(html).contains("suggest-preview-title", "ตัวอย่าง ยังไม่บันทึก", "กดบันทึกเพื่อยืนยัน", LEADER)
                .contains("disabled=\"disabled\"")
                .doesNotContain("/suggestions/");
        assertThat(suggestions.count()).isZero();
        assertThat(resumes.findByUserId(aliceUser.getId())).isEmpty();

        // มีเรซูเม่แล้ว: preview ข้อความใหม่ ไม่แตะเรซูเม่ที่บันทึกไว้และไม่เพิ่ม/ลบแถวข้อเสนอ
        Resume saved = save(SAVED_TEXT);
        List<Long> before = suggestions.findAll().stream().map(SkillSuggestion::getId).sorted().toList();
        int skillsBefore = resumeSkills.findByResumeId(saved.getId()).size();
        assertThat(before).hasSize(2);
        clearInvocations(nlpClient);
        preview(DRAFT_TEXT);
        verify(nlpClient).infer(DRAFT_TEXT);
        assertThat(suggestions.findAll().stream().map(SkillSuggestion::getId).sorted().toList()).isEqualTo(before);
        assertThat(suggestions.findAll()).allMatch(s -> s.getStatus() == SuggestionStatus.PENDING);
        Resume after = resumes.findByUserId(aliceUser.getId()).orElseThrow();
        assertThat(after.getRawText()).isEqualTo(SAVED_TEXT);
        assertThat(resumeSkills.findByResumeId(saved.getId())).hasSize(skillsBefore);
    }

    @Test
    void previewStillWorksWithoutCardOrErrorWhenInferFailsOrIsOff() throws Exception {
        when(nlpClient.infer(anyString())).thenThrow(new RuntimeException("NLP down"));
        MvcResult down = preview(DRAFT_TEXT);
        assertThat(previewNames(down)).isEmpty();
        assertThat(down.getResponse().getContentAsString())
                .contains("ทักษะที่ตรวจพบจากข้อความ (ยังไม่บันทึก)", "Java")
                .doesNotContain("suggest-preview-title");

        reset(nlpClient); // NLP_INFER=0: NlpClient จริงคืนรายการว่าง
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        when(nlpClient.infer(anyString())).thenReturn(List.of());
        MvcResult off = preview(DRAFT_TEXT);
        assertThat(previewNames(off)).isEmpty();
        assertThat(off.getResponse().getContentAsString()).doesNotContain("suggest-preview-title");
        assertThat(suggestions.count()).isZero();
    }

    @Test
    void previewSkipsSkillsAlreadyPresentInactiveOrDismissed() throws Exception {
        String unknown = "ทักษะที่ไม่มีในพจนานุกรม";
        // ทักษะที่ "คำนวณทักษะ" พบตรง ๆ ในข้อความนี้ (TEAM) ไม่ถูกเสนอ
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming"), new ExtractedSkill(TEAM, "soft")));
        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(TEAM, "soft", "T1", "ทำงานร่วมกับเพื่อน"),
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีม"),
                new InferredSkill(unknown, "soft", "X1", "ประโยคสมมติ")));
        assertThat(previewNames(preview(DRAFT_TEXT))).containsExactly(LEADER);

        // บันทึก: TEAM อยู่ในทักษะของเรซูเม่, ปฏิเสธ TIME
        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีม"),
                new InferredSkill(TIME, "soft", "M1", "ส่งงานตรงเวลา")));
        Resume saved = save(SAVED_TEXT);
        Long timeId = suggestions.findByResumeIdAndStatusOrderByIdAsc(saved.getId(), SuggestionStatus.PENDING).stream()
                .filter(s -> s.getSkillName().equals(TIME)).findFirst().orElseThrow().getId();
        mvc.perform(post("/student/resume/suggestions/" + timeId + "/dismiss").with(csrf()).with(alice));
        assertThat(suggestions.findById(timeId).orElseThrow().getStatus()).isEqualTo(SuggestionStatus.DISMISSED);

        // ร่างใหม่ที่ไม่มี TEAM ตรง ๆ: TEAM (มีในเรซูเม่แล้ว), TIME (เคยปฏิเสธ), ทักษะนอกพจนานุกรม ไม่ถูกเสนอ
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        when(nlpClient.infer(anyString())).thenReturn(List.of(
                new InferredSkill(TEAM, "soft", "T1", "ทำงานร่วมกับเพื่อน"),
                new InferredSkill(TIME, "soft", "M1", "ส่งงานตรงเวลา"),
                new InferredSkill(LEADER, "soft", "L1", "เป็นหัวหน้าทีม"),
                new InferredSkill(unknown, "soft", "X1", "ประโยคสมมติ")));
        assertThat(previewNames(preview(DRAFT_TEXT))).containsExactly(LEADER);

        // ปิดใช้งาน LEADER ในพจนานุกรม: ไม่ถูกเสนอ และไม่มีการ์ด
        var entry = skillEntries.findByNameIgnoreCase(LEADER).orElseThrow();
        dictionary.toggleSkill(entry.getId());
        try {
            MvcResult r = preview(DRAFT_TEXT);
            assertThat(previewNames(r)).isEmpty();
            assertThat(r.getResponse().getContentAsString()).doesNotContain("suggest-preview-title");
        } finally {
            dictionary.toggleSkill(entry.getId());
        }
    }
}
