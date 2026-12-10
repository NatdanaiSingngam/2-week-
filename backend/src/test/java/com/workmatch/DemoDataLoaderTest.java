/*
 * ==== Workmatch · Backend · ทดสอบ (JUnit) ====
 * ทดสอบ: ข้อมูลสาธิต (profile demo) สร้างบัญชีและข้อมูลถูกต้อง และรันซ้ำไม่สร้างซ้ำ
 * รัน: cd backend แล้ว mvnw test (ใช้ฐานข้อมูล H2 และจำลอง NLP ด้วย Mockito ไม่ต้องเปิด MySQL/NLP)
 */
package com.workmatch;

import com.workmatch.demo.DemoDataLoader;
import com.workmatch.entity.Role;
import com.workmatch.entity.User;
import com.workmatch.nlp.ExtractedSkill;
import com.workmatch.nlp.MatchResult;
import com.workmatch.nlp.NlpClient;
import com.workmatch.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** งาน A5: ข้อมูลตัวอย่าง (profile demo) สร้างครบ เข้ารหัส BCrypt มีคะแนน และรันซ้ำไม่สร้างซ้ำ */
@SpringBootTest
@ActiveProfiles("demo")
class DemoDataLoaderTest {

    @Autowired DemoDataLoader loader;
    @Autowired UserRepository users;
    @Autowired ResumeRepository resumes;
    @Autowired ResumeSkillRepository resumeSkills;
    @Autowired JobRepository jobs;
    @Autowired JobSkillRepository jobSkills;
    @Autowired MatchRepository matches;
    @Autowired PasswordEncoder encoder;
    @Autowired StudentProfileRepository studentProfiles;
    @Autowired CompanyProfileRepository companyProfiles;
    @Autowired JobApplicationRepository applications;
    @MockBean NlpClient nlpClient;

    @Test
    void createsDemoAccountsResumesJobsAndScoresOnce() {
        matches.deleteAll();
        resumeSkills.deleteAll();
        resumes.deleteAll();
        jobSkills.deleteAll();
        jobs.deleteAll();
        users.deleteAll();
        when(nlpClient.extractSkills(anyString())).thenReturn(List.of(
                new ExtractedSkill("Python", "programming"), new ExtractedSkill("Git", "tools")));
        when(nlpClient.match(anyList(), anyList(), any())).thenReturn(new MatchResult(50.0, 50.0, List.of("Python"), List.of("Git")));

        loader.run();

        // 4 นักศึกษา + 5 บริษัท (รวมบริษัทที่ถูกระงับ) + 1 ผู้ดูแลระบบ (ส่วนเสริมตามเอกสารบทที่ 3)
        assertThat(users.count()).isEqualTo(10);
        assertThat(resumes.count()).isEqualTo(4);
        assertThat(jobs.count()).isEqualTo(8);
        assertThat(matches.count()).isEqualTo(32); // 18 (3 เรซูเม่ x 6 ประกาศแรก) + 3 (Full Stack x 3 เรซูเม่) + 3 (ประกาศบริษัทที่ถูกระงับ x 3 เรซูเม่) + 8 (เรซูเม่ student4 x 8 ประกาศ) = 4 เรซูเม่ x 8 ประกาศ
        User s1 = users.findByEmail(DemoDataLoader.MARKER_EMAIL).orElseThrow();
        assertThat(s1.getPasswordHash()).startsWith("$2");
        assertThat(encoder.matches(DemoDataLoader.DEMO_PASSWORD, s1.getPasswordHash())).isTrue();
        assertThat(users.findByEmail(DemoDataLoader.ADMIN_EMAIL).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
        assertThat(studentProfiles.count()).isEqualTo(4);
        assertThat(companyProfiles.count()).isEqualTo(5);
        // มีครบทุกสถานะไว้สาธิต: company1 ผ่าน, company2 รออนุมัติ, company4 ไม่อนุมัติ
        for (var expected : java.util.Map.of("company1@demo.workmatch.test", com.workmatch.entity.VerificationStatus.APPROVED,
                "company2@demo.workmatch.test", com.workmatch.entity.VerificationStatus.PENDING,
                DemoDataLoader.REJECTED_COMPANY_EMAIL, com.workmatch.entity.VerificationStatus.REJECTED).entrySet()) {
            Long id = users.findByEmail(expected.getKey()).orElseThrow().getId();
            assertThat(companyProfiles.findByUserId(id).orElseThrow().getVerificationStatus()).isEqualTo(expected.getValue());
        }
        for (String mail : List.of(DemoDataLoader.TEST_STUDENT_EMAIL, DemoDataLoader.TEST_COMPANY_EMAIL)) {
            assertThat(encoder.matches("Demo1234", users.findByEmail(mail).orElseThrow().getPasswordHash())).isTrue();
        }
        // บริษัทที่ถูกระงับ: อนุมัติแล้วแต่บัญชีถูกปิด
        User suspended = users.findByEmail(DemoDataLoader.SUSPENDED_COMPANY_EMAIL).orElseThrow();
        assertThat(suspended.isEnabled()).isFalse();
        assertThat(companyProfiles.findByUserId(suspended.getId()).orElseThrow().getVerificationStatus())
                .isEqualTo(com.workmatch.entity.VerificationStatus.APPROVED);
        // ใบสมัครตัวอย่าง: ล็อกคะแนนแล้ว 6 ใบ และมี 1 ใบที่ตั้งใจให้ยังไม่ล็อก
        assertThat(applications.findAll().stream().filter(com.workmatch.entity.JobApplication::isScoreLocked).count()).isEqualTo(6);
        assertThat(applications.findAll().stream().filter(a -> !a.isScoreLocked()).count()).isEqualTo(1);
        long applicationsAfterFirstRun = applications.count();
        assertThat(applicationsAfterFirstRun).isEqualTo(7);

        loader.run(); // รันซ้ำต้องไม่สร้างซ้ำ
        assertThat(users.count()).isEqualTo(10);
        assertThat(jobs.count()).isEqualTo(8);
        assertThat(matches.count()).isEqualTo(32);
        assertThat(applications.count()).isEqualTo(applicationsAfterFirstRun);
    }
}
