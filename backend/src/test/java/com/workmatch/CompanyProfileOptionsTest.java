/*
 * ==== Workmatch · Backend · เทสต์ตัวเลือกโปรไฟล์บริษัท ====
 * หน้าที่: ประเภทกิจการ (dropdown + "อื่น ๆ") และรูปแบบการคัดเลือก (checkbox หลายข้อ) ในหน้า /company/profile
 *          ค่าเดิมนอกรายการไม่หาย, ค่าแปลกปลอมถูกปฏิเสธ, ตัวกรองประเภทกิจการฝั่งนักศึกษายังทำงาน
 */
package com.workmatch;

import com.workmatch.entity.CompanyProfile;
import com.workmatch.entity.User;
import com.workmatch.entity.VerificationStatus;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import com.workmatch.service.BusinessTypes;
import com.workmatch.service.RegistrationService;
import com.workmatch.service.SelectionMethods;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CompanyProfileOptionsTest {

    private static final String SOFTWARE = "ซอฟต์แวร์/ไอที/ดิจิทัล";
    private static final String FINANCE = "การเงิน/ธนาคาร/ประกันภัย";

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

    private final RequestPostProcessor company = user("opt-co@test.com").roles("COMPANY");
    private final RequestPostProcessor student = user("opt-st@test.com").roles("STUDENT");
    private User companyUser;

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
        when(nlpClient.match(anyList(), anyList(), any())).thenReturn(new MatchResult(80.0, 80.0, List.of("Java"), List.of()));
        companyUser = registration.register("บริษัท ตัวเลือก", "opt-co@test.com", "password123", "COMPANY");
        registration.register("นักศึกษา ตัวเลือก", "opt-st@test.com", "password123", "STUDENT");
        TestCompanies.approve(companyProfiles, companyUser);
    }

    private MockHttpServletRequestBuilder save() {
        return post("/company/profile").with(csrf()).with(company).param("companyName", "บริษัท ตัวเลือก");
    }

    private CompanyProfile stored() {
        return companyProfiles.findByUserId(companyUser.getId()).orElseThrow();
    }

    private void storeRaw(String businessType, String selection) {
        CompanyProfile p = stored();
        p.setBusinessType(businessType);
        p.setSelectionMethod(selection);
        companyProfiles.save(p);
    }

    private String page(String url, RequestPostProcessor as) throws Exception {
        return mvc.perform(get(url).with(as)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void formShowsDropdownAndCheckboxesInsteadOfFreeText() throws Exception {
        String html = page("/company/profile", company);
        assertThat(html).contains("<select id=\"businessTypeChoice\" name=\"businessTypeChoice\"");
        for (String t : BusinessTypes.ALL) assertThat(html).contains("<option value=\"" + t + "\"");
        assertThat(html).contains("<option value=\"อื่น ๆ\"").contains("อื่น ๆ (ระบุเอง)");
        for (String m : SelectionMethods.ALL) assertThat(html).contains("name=\"selectionMethods\" value=\"" + m + "\"");
        assertThat(html).doesNotContain("name=\"businessType\"").doesNotContain("name=\"selectionMethod\"");
        // ช่อง "อื่น ๆ" ซ่อนไว้จนกว่าจะเลือก และมีแค่ตัวเลือก "อื่น ๆ" ที่สลับช่องได้
        assertThat(html).contains("id=\"businessTypeOtherField\" hidden=\"hidden\"").contains("id=\"selectionOtherField\" style=\"margin-top:10px\" hidden=\"hidden\"");
        assertThat(html.split("data-other-toggle=\"selectionOtherField\"", -1)).hasSize(2);
    }

    @Test
    void savesSelectedBusinessTypeAndSeveralSelectionMethods() throws Exception {
        mvc.perform(save().param("businessTypeChoice", FINANCE)
                        .param("selectionMethods", "สัมภาษณ์", "พิจารณาจากเรซูเม่/ผลงาน", "ข้อเขียน")
                        .param("selectionMethodOther", "ข้อความนี้ไม่ถูกเก็บเพราะไม่ได้ติ๊กอื่น ๆ"))
                .andExpect(redirectedUrl("/company/profile")).andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        assertThat(stored().getBusinessType()).isEqualTo(FINANCE);
        // เรียงตามลำดับในรายการ คั่นด้วย ", "
        assertThat(stored().getSelectionMethod()).isEqualTo("พิจารณาจากเรซูเม่/ผลงาน, ข้อเขียน, สัมภาษณ์");

        String html = page("/company/profile", company);
        assertThat(html).contains("<option value=\"" + FINANCE + "\" selected=\"selected\"");
        assertThat(html).contains("value=\"ข้อเขียน\" checked=\"checked\"").contains("value=\"สัมภาษณ์\" checked=\"checked\"")
                .doesNotContain("value=\"ทดสอบปฏิบัติ\" checked=\"checked\"");
    }

    @Test
    void otherBusinessTypeAndOtherSelectionKeepTheirText() throws Exception {
        mvc.perform(save().param("businessTypeChoice", "อื่น ๆ").param("businessTypeOther", "  ที่ปรึกษาธุรกิจ  ")
                        .param("selectionMethods", "ทดสอบปฏิบัติ", "อื่น ๆ").param("selectionMethodOther", "ทำงานกลุ่ม"))
                .andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        assertThat(stored().getBusinessType()).isEqualTo("ที่ปรึกษาธุรกิจ");
        assertThat(stored().getSelectionMethod()).isEqualTo("ทดสอบปฏิบัติ, ทำงานกลุ่ม");

        mvc.perform(save().param("businessTypeChoice", "").param("selectionMethods", ""))
                .andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        assertThat(stored().getBusinessType()).isNull();
        assertThat(stored().getSelectionMethod()).isNull();
    }

    @Test
    void legacyValuesOutsideTheListAreShownAsOtherAndSavedBackUnchanged() throws Exception {
        String legacyType = "ไอที / เทคโนโลยีสารสนเทศ";
        String legacySelection = "สัมภาษณ์ออนไลน์,ทดสอบปฏิบัติ";
        storeRaw(legacyType, legacySelection);

        String html = page("/company/profile", company);
        assertThat(html).contains("<option value=\"อื่น ๆ\" selected=\"selected\"")
                .contains("id=\"businessTypeOther\" name=\"businessTypeOther\" maxlength=\"150\" value=\"" + legacyType + "\"")
                .doesNotContain("id=\"businessTypeOtherField\" hidden");
        assertThat(html).contains("value=\"ทดสอบปฏิบัติ\" checked=\"checked\"").contains("data-other-toggle=\"selectionOtherField\" checked=\"checked\"")
                .contains("value=\"สัมภาษณ์ออนไลน์\"").doesNotContain("id=\"selectionOtherField\" hidden");

        // ส่งฟอร์มกลับโดยไม่แก้: ค่าเดิมต้องเหมือนเดิมทุกตัวอักษร
        mvc.perform(save().param("businessTypeChoice", "อื่น ๆ").param("businessTypeOther", legacyType)
                        .param("selectionMethods", "ทดสอบปฏิบัติ", "อื่น ๆ").param("selectionMethodOther", "สัมภาษณ์ออนไลน์"))
                .andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        assertThat(stored().getBusinessType()).isEqualTo(legacyType);
        assertThat(stored().getSelectionMethod()).isEqualTo(legacySelection);

        // แก้แล้ว: บันทึกเป็นรูปแบบใหม่
        mvc.perform(save().param("businessTypeChoice", SOFTWARE).param("selectionMethods", "สัมภาษณ์"))
                .andExpect(flash().attribute("message", "บันทึกข้อมูลแล้ว"));
        assertThat(stored().getBusinessType()).isEqualTo(SOFTWARE);
        assertThat(stored().getSelectionMethod()).isEqualTo("สัมภาษณ์");
    }

    @Test
    void valuesOutsideTheListSentDirectlyAreRejected() throws Exception {
        storeRaw(SOFTWARE, "สัมภาษณ์");
        mvc.perform(save().param("businessTypeChoice", "บริษัทแฮก<script>").param("selectionMethods", "สัมภาษณ์"))
                .andExpect(redirectedUrl("/company/profile"))
                .andExpect(flash().attribute("error", "ประเภทกิจการไม่อยู่ในรายการที่กำหนด กรุณาเลือกจากรายการ"));
        mvc.perform(save().param("businessTypeChoice", "อื่น ๆ").param("businessTypeOther", "   "))
                .andExpect(flash().attribute("error", "กรุณาระบุประเภทกิจการในช่อง \"อื่น ๆ\""));
        mvc.perform(save().param("businessTypeChoice", FINANCE).param("selectionMethods", "สัมภาษณ์", "จ่ายเงินเพื่อผ่าน"))
                .andExpect(flash().attribute("error", "รูปแบบการคัดเลือกไม่อยู่ในรายการที่กำหนด กรุณาเลือกจากรายการ"));
        mvc.perform(save().param("businessTypeChoice", FINANCE).param("selectionMethods", "อื่น ๆ"))
                .andExpect(flash().attribute("error", "กรุณาระบุรูปแบบการคัดเลือกในช่อง \"อื่น ๆ\""));
        mvc.perform(save().param("businessTypeChoice", "อื่น ๆ").param("businessTypeOther", "ก".repeat(151)))
                .andExpect(flash().attribute("error", "ประเภทกิจการยาวเกิน 150 ตัวอักษร"));
        // ไม่มีอะไรถูกบันทึก
        assertThat(stored().getBusinessType()).isEqualTo(SOFTWARE);
        assertThat(stored().getSelectionMethod()).isEqualTo("สัมภาษณ์");
    }

    @Test
    void studentBusinessTypeFilterStillWorks() throws Exception {
        mvc.perform(save().param("businessTypeChoice", SOFTWARE).param("selectionMethods", "สัมภาษณ์"));
        mvc.perform(post("/company/jobs").with(csrf()).with(company).param("title", "ตำแหน่งทดสอบตัวเลือก").param("description", "ใช้ Java"));

        String all = page("/student/jobs", student);
        assertThat(all).contains("<option value=\"" + SOFTWARE + "\"").contains("ตำแหน่งทดสอบตัวเลือก");
        assertThat(page("/student/jobs?type=" + SOFTWARE, student)).contains("ตำแหน่งทดสอบตัวเลือก");
        assertThat(page("/student/jobs?type=" + FINANCE, student)).doesNotContain("ตำแหน่งทดสอบตัวเลือก");

        // ค่าเดิมนอกรายการยังกรองได้เหมือนเดิม
        storeRaw("ไอที / เทคโนโลยีสารสนเทศ", null);
        assertThat(page("/student/jobs", student)).contains("<option value=\"ไอที / เทคโนโลยีสารสนเทศ\"");
        assertThat(page("/student/jobs?type=ไอที / เทคโนโลยีสารสนเทศ", student)).contains("ตำแหน่งทดสอบตัวเลือก");
    }

    @Test
    void optionHelpersRoundTrip() {
        assertThat(BusinessTypes.toForm(null)).isEqualTo(new BusinessTypes.Form("", ""));
        assertThat(BusinessTypes.toForm(" " + SOFTWARE + " ")).isEqualTo(new BusinessTypes.Form(SOFTWARE, ""));
        assertThat(BusinessTypes.toForm("โรงงานเฉพาะทาง")).isEqualTo(new BusinessTypes.Form("อื่น ๆ", "โรงงานเฉพาะทาง"));
        assertThat(BusinessTypes.resolve(SOFTWARE, "ไม่สนใจ")).isEqualTo(SOFTWARE);
        assertThatThrownBy(() -> BusinessTypes.resolve("ไอที", null)).isInstanceOf(IllegalArgumentException.class);

        SelectionMethods.Form f = SelectionMethods.toForm("สัมภาษณ์, ทดสอบปฏิบัติ + Pair programming");
        assertThat(f.checked()).containsExactly("สัมภาษณ์", "อื่น ๆ");
        assertThat(f.other()).isEqualTo("ทดสอบปฏิบัติ + Pair programming");
        assertThat(SelectionMethods.resolve(List.of("สัมภาษณ์", "อื่น ๆ"), f.other(), "สัมภาษณ์, ทดสอบปฏิบัติ + Pair programming"))
                .isEqualTo("สัมภาษณ์, ทดสอบปฏิบัติ + Pair programming");
        assertThat(SelectionMethods.resolve(List.of("ข้อเขียน"), "", null)).isEqualTo("ข้อเขียน");
        assertThat(SelectionMethods.resolve(null, null, "สัมภาษณ์")).isNull();
    }

    @Test
    void demoDataUsesValuesFromTheLists() throws Exception {
        String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/workmatch/demo/DemoDataLoader.java"));
        var m = java.util.regex.Pattern.compile("\\(ที่อยู่สมมติ\\)\",\\s*\"([^\"]*)\", \"[^\"]*\", \"([^\"]*)\"").matcher(src);
        int count = 0;
        while (m.find()) {
            count++;
            assertThat(BusinessTypes.ALL).contains(m.group(1));
            for (String part : m.group(2).split(SelectionMethods.SEPARATOR)) assertThat(SelectionMethods.ALL).contains(part);
        }
        assertThat(count).isEqualTo(5);
    }
}
