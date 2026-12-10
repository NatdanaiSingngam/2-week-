/*
 * ==== Workmatch · Backend · เทสต์โมดูล 6 ====
 * หน้าที่: เครื่องมือผู้ดูแล: ลบทักษะ (tombstone), แก้คำพ้อง, เพิ่ม/แก้/ลบผู้ใช้
 * หมายเหตุ: ส่วนที่ต้องใช้ดัชนี fuzzy (near-match ของ PR #14) ต้องรันซ้ำหลัง merge PR #14 ดู docs/decisions-checklist.md
 */
package com.workmatch;

import com.workmatch.entity.JobStatus;
import com.workmatch.entity.Role;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.nlp.NlpClient.DictionaryItem;
import com.workmatch.repository.*;
import com.workmatch.service.AdminService;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AdminToolsTest {

    @Autowired MockMvc mvc;
    @Autowired RegistrationService registration;
    @Autowired AdminService adminService;
    @Autowired DictionaryService dictionary;
    @Autowired UserRepository users;
    @Autowired CompanyProfileRepository companyProfiles;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired JobApplicationRepository applications;
    @Autowired BookmarkRepository bookmarks;
    @Autowired MatchRepository matches;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @Autowired SkillEntryRepository skills;
    @Autowired SkillSynonymRepository synonyms;
    @Autowired DeletedDictionaryTermRepository deletedTerms;
    @SpyBean StoredFileRepository storedFiles;
    @MockBean NlpClient nlpClient;

    private final RequestPostProcessor company = user("m6-co@test.com").roles("COMPANY");
    private final RequestPostProcessor student = user("m6-st@test.com").roles("STUDENT");
    private final RequestPostProcessor admin = user("m6-ad@test.com").roles("ADMIN");

    private User companyUser;
    private User studentUser;
    private User adminUser;

    @BeforeEach
    void setUp() {
        applications.deleteAll();
        bookmarks.deleteAll();
        matches.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        synonyms.deleteAll();
        skills.deleteAll();
        deletedTerms.deleteAll();
        users.deleteAll();
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(new ExtractedSkill("Java", "programming")));
        when(nlpClient.match(anyList(), anyList(), any()))
                .thenReturn(new MatchResult(80.0, 80.0, List.of("Java"), List.of()));
        companyUser = registration.register("บริษัท โมดูลหก", "m6-co@test.com", "password123", "COMPANY");
        TestCompanies.approve(companyProfiles, companyUser); // โมดูล 5: บริษัทต้องได้รับอนุมัติก่อนลงประกาศ
        studentUser = registration.register("นักศึกษา โมดูลหก", "m6-st@test.com", "password123", "STUDENT");
        adminUser = registration.createAdmin("แอดมิน", "m6-ad@test.com", "password123");
    }

    // ---------- ลบทักษะ ----------

    @SuppressWarnings("unchecked")
    private List<DictionaryItem> lastPushedDictionary() {
        ArgumentCaptor<List<DictionaryItem>> cap = ArgumentCaptor.forClass(List.class);
        verify(nlpClient, atLeastOnce()).replaceDictionary(cap.capture());
        return cap.getValue();
    }

    @Test
    void deletingASkillRemovesItWithItsSynonymsAndPushesTheNewDictionaryToNlp() throws Exception {
        var go = dictionary.addSkill("Golang", "programming");
        dictionary.addSkill("Rust", "programming");
        dictionary.addSynonym("Go lang", "Golang");

        mvc.perform(post("/admin/skills/" + go.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(redirectedUrl("/admin/skills"));

        assertThat(skills.findByNameIgnoreCase("Golang")).isEmpty();
        assertThat(synonyms.findByAliasIgnoreCase("Go lang")).isEmpty();
        List<DictionaryItem> pushed = lastPushedDictionary();
        assertThat(pushed).extracting(DictionaryItem::name).contains("Rust").doesNotContain("Golang");
        assertThat(pushed).flatExtracting(DictionaryItem::aliases).doesNotContain("Go lang");
        assertThat(deletedTerms.existsByTerm("golang")).isTrue();
        assertThat(deletedTerms.existsByTerm("go lang")).isTrue();
    }

    @Test
    void aDeletedSkillIsNotBroughtBackFromTheCsvAtStartupButCanBeAddedAgainOnPurpose() {
        var go = dictionary.addSkill("Golang", "programming");
        dictionary.addSynonym("Go lang", "Golang");
        dictionary.deleteSkill(go.getId());
        // ไฟล์ CSV ที่ NLP ส่งกลับมายังมีคำที่ลบ (เช่นซิงก์ไม่สำเร็จตอนลบ หรือทีมแก้ไฟล์ผ่าน git)
        when(nlpClient.fetchDictionary()).thenReturn(List.of(
                new DictionaryItem("Golang", "programming", List.of("Go lang")),
                new DictionaryItem("Zig", "programming", List.of())));

        int added = dictionary.importFromNlp();

        assertThat(added).isEqualTo(1); // เฉพาะ Zig
        assertThat(skills.findByNameIgnoreCase("Golang")).isEmpty();
        assertThat(synonyms.findByAliasIgnoreCase("Go lang")).isEmpty();
        assertThat(skills.findByNameIgnoreCase("Zig")).isPresent();

        dictionary.addSkill("Golang", "programming"); // ผู้ดูแลเพิ่มกลับเอง
        assertThat(deletedTerms.existsByTerm("golang")).isFalse();
        assertThat(skills.findByNameIgnoreCase("Golang")).isPresent();
    }

    @Test
    void aSkillUsedByAnOpenJobCannotBeDeletedButCanOnceTheJobIsClosed() throws Exception {
        var java = dictionary.addSkill("Java", "programming");
        mvc.perform(post("/company/jobs").with(csrf()).with(company).param("title", "งานใช้ Java").param("description", "ใช้ Java"));
        var job = jobs.findByCompanyId(companyUser.getId()).get(0);
        assertThat(jobSkills.countOpenJobsUsing("java")).isEqualTo(1);

        assertThatThrownBy(() -> dictionary.deleteSkill(java.getId()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ปิดใช้งาน");
        mvc.perform(post("/admin/skills/" + java.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(flash().attribute("error", org.hamcrest.Matchers.containsString("ปิดใช้งาน")));
        assertThat(skills.findByNameIgnoreCase("Java")).isPresent();
        assertThat(deletedTerms.existsByTerm("java")).isFalse();

        job.setStatus(JobStatus.CLOSED);
        jobs.save(job);
        dictionary.deleteSkill(java.getId());
        assertThat(skills.findByNameIgnoreCase("Java")).isEmpty();
    }

    // ---------- แก้กลุ่มคำพ้อง ----------

    @Test
    void editingASynonymChangesTheWordOrMovesItToAnotherSkillAndReloadsNlp() throws Exception {
        var js = dictionary.addSkill("JavaScript", "programming");
        var ts = dictionary.addSkill("TypeScript", "programming");
        dictionary.addSynonym("JS", "JavaScript");
        long id = synonyms.findByAliasIgnoreCase("JS").orElseThrow().getId();

        mvc.perform(post("/admin/synonyms/" + id).with(csrf()).with(admin).param("alias", "Java Script").param("target", "JavaScript"))
                .andExpect(redirectedUrl("/admin/synonyms"));
        assertThat(synonyms.findById(id).orElseThrow().getAlias()).isEqualTo("Java Script");
        assertThat(lastPushedDictionary()).filteredOn(i -> i.name().equals("JavaScript"))
                .flatExtracting(DictionaryItem::aliases).containsExactly("Java Script");
        assertThat(deletedTerms.existsByTerm("js")).isTrue(); // คำเดิมไม่ถูกเติมกลับจากไฟล์

        mvc.perform(post("/admin/synonyms/" + id).with(csrf()).with(admin).param("alias", "Java Script").param("target", "TypeScript"));
        assertThat(synonyms.findById(id).orElseThrow().getSkill().getId()).isEqualTo(ts.getId());
        assertThat(lastPushedDictionary()).filteredOn(i -> i.name().equals("TypeScript"))
                .flatExtracting(DictionaryItem::aliases).containsExactly("Java Script");
        assertThat(js.getId()).isNotNull();
    }

    @Test
    void aSynonymCannotDuplicateAnotherSkillOrSynonym() {
        dictionary.addSkill("JavaScript", "programming");
        dictionary.addSkill("Python", "programming");
        dictionary.addSynonym("JS", "JavaScript");
        dictionary.addSynonym("Py", "Python");
        long js = synonyms.findByAliasIgnoreCase("JS").orElseThrow().getId();

        assertThatThrownBy(() -> dictionary.updateSynonym(js, "Python", "JavaScript"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ชื่อทักษะหลัก");
        assertThatThrownBy(() -> dictionary.updateSynonym(js, "py", "JavaScript"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("มีคำพ้อง");
        assertThatThrownBy(() -> dictionary.updateSynonym(js, "JavaScript", "JavaScript"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dictionary.updateSynonym(js, "JS", "ไม่มีทักษะนี้"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ไม่พบทักษะหลัก");
        assertThat(synonyms.findById(js).orElseThrow().getAlias()).isEqualTo("JS");
        dictionary.updateSynonym(js, "JS", "JavaScript"); // ใช้คำเดิมของตัวเองได้
    }

    // ---------- เพิ่ม / แก้ผู้ใช้ ----------

    @Test
    void adminCanCreateAnAccountWithAHashedPasswordAndThePasswordIsNeverShownAgain() throws Exception {
        String body = mvc.perform(post("/admin/users").with(csrf()).with(admin)
                        .param("name", "นักศึกษา ใหม่").param("email", "new-st@test.com").param("password", "Init-pass-123").param("role", "STUDENT"))
                .andExpect(redirectedUrl("/admin/users")).andExpect(flash().attributeExists("message"))
                .andReturn().getResponse().getContentAsString();
        User created = users.findByEmail("new-st@test.com").orElseThrow();
        assertThat(created.getRole()).isEqualTo(Role.STUDENT);
        assertThat(created.getPasswordHash()).isNotEqualTo("Init-pass-123").startsWith("$2");
        mvc.perform(formLogin("/login").user("new-st@test.com").password("Init-pass-123")).andExpect(redirectedUrl("/student/dashboard"));
        String list = mvc.perform(get("/admin/users").with(admin)).andReturn().getResponse().getContentAsString();
        assertThat(list).contains("new-st@test.com").doesNotContain("Init-pass-123").doesNotContain("$2");
        assertThat(body).doesNotContain("Init-pass-123");

        mvc.perform(post("/admin/users").with(csrf()).with(admin).param("name", "ซ้ำ").param("email", "new-st@test.com")
                        .param("password", "Init-pass-123").param("role", "COMPANY"))
                .andExpect(flash().attribute("error", "อีเมลนี้ถูกใช้แล้ว"));
        mvc.perform(post("/admin/users").with(csrf()).with(admin).param("name", "สั้น").param("email", "short@test.com")
                        .param("password", "123").param("role", "COMPANY"))
                .andExpect(flash().attribute("error", org.hamcrest.Matchers.containsString("8 ตัวอักษร")));
        assertThat(users.existsByEmail("short@test.com")).isFalse();
    }

    @Test
    void adminCanEditANonAdminUserButNotWithADuplicateEmailOrAnAdminAccount() throws Exception {
        mvc.perform(post("/admin/users/" + studentUser.getId()).with(csrf()).with(admin)
                .param("name", "ชื่อใหม่").param("email", "Renamed@Test.com")).andExpect(redirectedUrl("/admin/users"));
        User u = users.findById(studentUser.getId()).orElseThrow();
        assertThat(u.getDisplayName()).isEqualTo("ชื่อใหม่");
        assertThat(u.getEmail()).isEqualTo("renamed@test.com");

        mvc.perform(post("/admin/users/" + studentUser.getId()).with(csrf()).with(admin)
                        .param("name", "ชื่อใหม่").param("email", "m6-co@test.com"))
                .andExpect(redirectedUrl("/admin/users?edit=" + studentUser.getId()))
                .andExpect(flash().attribute("error", "อีเมลนี้ถูกใช้แล้ว"));
        mvc.perform(post("/admin/users/" + adminUser.getId()).with(csrf()).with(admin)
                        .param("name", "x").param("email", "x@test.com"))
                .andExpect(flash().attributeExists("error"));
        assertThat(users.findById(adminUser.getId()).orElseThrow().getEmail()).isEqualTo("m6-ad@test.com");
    }

    // ---------- ลบผู้ใช้ ----------

    private void giveStudentData() throws Exception {
        mvc.perform(post("/company/jobs").with(csrf()).with(company).param("title", "ตำแหน่งโมดูลหก").param("description", "ใช้ Java"));
        mvc.perform(post("/student/resume").with(csrf()).with(student).param("text", "เขียน Java"));
        Long jobId = jobs.findByCompanyId(companyUser.getId()).get(0).getId();
        mvc.perform(post("/student/jobs/" + jobId + "/bookmark").with(csrf()).with(student));
        mvc.perform(post("/student/jobs/" + jobId + "/apply").with(csrf()).with(student));
    }

    @Test
    void deletingAStudentRemovesAllTheirDataAndOnlyTheirs() throws Exception {
        giveStudentData();
        User other = registration.registerStudent("คนอื่น", "ทดสอบ", "65000001", "m6-other@test.com", "password123");
        mvc.perform(post("/student/resume").with(csrf()).with(user("m6-other@test.com").roles("STUDENT")).param("text", "เขียน Java"));
        Long jobId = jobs.findByCompanyId(companyUser.getId()).get(0).getId();
        assertThat(applications.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isTrue();
        assertThat(matches.count()).isEqualTo(2);

        mvc.perform(get("/admin/users/" + studentUser.getId() + "/delete").with(admin))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("ลบบัญชีถาวร")));
        mvc.perform(post("/admin/users/" + studentUser.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(redirectedUrl("/admin/users")).andExpect(flash().attributeExists("message"));

        assertThat(users.findById(studentUser.getId())).isEmpty();
        assertThat(resumes.findByUserId(studentUser.getId())).isEmpty();
        assertThat(applications.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isFalse();
        assertThat(bookmarks.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isFalse();
        assertThat(matches.count()).isEqualTo(1);
        assertThat(resumes.findByUserId(other.getId())).isPresent();
        assertThat(jobs.findById(jobId)).isPresent();
    }

    @Test
    void aCompanyWithApplicationsCannotBeDeletedButOneWithoutIsRemovedWithItsJobs() throws Exception {
        giveStudentData();
        Long jobId = jobs.findByCompanyId(companyUser.getId()).get(0).getId();

        mvc.perform(post("/admin/users/" + companyUser.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(flash().attribute("error", org.hamcrest.Matchers.containsString("ระงับ")));
        assertThat(users.findById(companyUser.getId())).isPresent();
        assertThat(jobs.findById(jobId)).isPresent();
        assertThat(applications.count()).isEqualTo(1);

        applications.deleteAll(); // ไม่มีใบสมัคร (เช่นนักศึกษาลบบัญชีไปแล้ว)
        mvc.perform(post("/admin/users/" + companyUser.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(flash().attributeExists("message"));
        assertThat(users.findById(companyUser.getId())).isEmpty();
        assertThat(companyProfiles.findByUserId(companyUser.getId())).isEmpty();
        assertThat(jobs.findById(jobId)).isEmpty();
        assertThat(jobSkills.findByJobId(jobId)).isEmpty();
        assertThat(bookmarks.count()).isZero();
        assertThat(matches.count()).isZero();
        assertThat(users.findById(studentUser.getId())).isPresent();
    }

    @Test
    void adminAccountsAndTheAdminThemselvesCannotBeDeleted() throws Exception {
        User second = registration.createAdmin("แอดมินสอง", "m6-ad2@test.com", "password123");
        mvc.perform(post("/admin/users/" + second.getId() + "/delete").with(csrf()).with(admin))
                .andExpect(flash().attribute("error", "ลบบัญชีผู้ดูแลระบบไม่ได้"));
        assertThatThrownBy(() -> adminService.deleteUser(adminUser.getId(), adminUser)).isInstanceOf(IllegalArgumentException.class);
        assertThat(users.findById(second.getId())).isPresent();
        assertThat(users.findById(adminUser.getId())).isPresent();
    }

    @Test
    void ifAnyStepOfDeletingAUserFailsNothingIsDeleted() throws Exception {
        giveStudentData();
        Long jobId = jobs.findByCompanyId(companyUser.getId()).get(0).getId();
        doThrow(new RuntimeException("จำลองว่าขั้นสุดท้ายพัง")).when(storedFiles).deleteByOwnerId(any());

        assertThatThrownBy(() -> adminService.deleteUser(studentUser.getId(), adminUser)).hasMessageContaining("จำลอง");

        Mockito.reset(storedFiles);
        assertThat(users.findById(studentUser.getId())).isPresent();
        assertThat(resumes.findByUserId(studentUser.getId())).isPresent();
        assertThat(applications.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isTrue();
        assertThat(bookmarks.existsByStudentIdAndJobId(studentUser.getId(), jobId)).isTrue();
        assertThat(matches.count()).isEqualTo(1);
    }

    @Test
    void theAdminPagesWithTheNewButtonsAndEditFormsRender() throws Exception {
        var sk = dictionary.addSkill("Golang", "programming");
        dictionary.addSynonym("Go lang", "Golang");
        long syn = synonyms.findByAliasIgnoreCase("Go lang").orElseThrow().getId();
        String skillsPage = mvc.perform(get("/admin/skills").with(admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(skillsPage).contains("/admin/skills/" + sk.getId() + "/delete");
        assertThat(mvc.perform(get("/admin/synonyms").param("edit", String.valueOf(syn)).with(admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).contains("name=\"alias\"").contains("Go lang");
        assertThat(mvc.perform(get("/admin/users").param("edit", String.valueOf(studentUser.getId())).with(admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).contains("id=\"edit-user\"").contains("เพิ่มบัญชีผู้ใช้");
    }
}
