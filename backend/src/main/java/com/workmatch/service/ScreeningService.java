/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/ScreeningService.java
 * หน้าที่: เอนจินคัดกรองผู้สมัคร (A04 UC-33, 2.7, แผนวันที่ 2 ธ.ค.) เทียบข้อมูลนักศึกษา 1 คนกับเกณฑ์ของประกาศ 1 ประกาศ
 *          แล้วคืนผล ผ่าน / ไม่ผ่าน / ข้อมูลไม่ครบ พร้อมเหตุผลรายเกณฑ์
 *          เกณฑ์ที่ใช้: คะแนนความสอดคล้องขั้นต่ำ, ทักษะบังคับ, GPA ขั้นต่ำ, สาขาวิชาที่รับ
 *          (เกณฑ์ช่วงสหกิจยังไม่ใช้ เพราะประกาศงานยังไม่มีช่องช่วงสหกิจที่ต้องการ ดู ScreeningCriteriaService)
 * อ่านข้อมูลจาก: job_screening_criteria, job_skills.is_required, student_profiles, resume_skills, matches
 * ถูกเรียกโดย: ApplicationService (รายชื่อผู้สมัคร, รายละเอียดผู้สมัคร, CSV)
 * เรียกใช้: JobScreeningCriteriaRepository, JobSkillRepository, StudentProfileRepository, ResumeRepository,
 *     ResumeSkillRepository, MatchService
 */
package com.workmatch.service;

import com.workmatch.dto.MatchView;
import com.workmatch.dto.Screening.Criterion;
import com.workmatch.dto.Screening.CriterionResult;
import com.workmatch.dto.Screening.Outcome;
import com.workmatch.dto.Screening.Result;
import com.workmatch.entity.Job;
import com.workmatch.entity.JobScreeningCriteria;
import com.workmatch.entity.JobSkill;
import com.workmatch.entity.Resume;
import com.workmatch.entity.ResumeSkill;
import com.workmatch.entity.StudentProfile;
import com.workmatch.entity.User;
import com.workmatch.repository.JobScreeningCriteriaRepository;
import com.workmatch.repository.JobSkillRepository;
import com.workmatch.repository.ResumeRepository;
import com.workmatch.repository.ResumeSkillRepository;
import com.workmatch.repository.StudentProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * กติกา (เกณฑ์ที่บริษัทเว้นว่าง = ไม่ตรวจข้อนั้น):
 * <ul>
 *   <li>คะแนนความสอดคล้อง: คะแนนจากตาราง matches ต้อง >= เกณฑ์ ยังไม่มีคะแนน = ข้อมูลไม่ครบ</li>
 *   <li>ทักษะบังคับ: เรซูเม่ต้องมีทักษะบังคับครบทุกตัว (ไม่สนตัวพิมพ์เล็ก/ใหญ่) ไม่มีเรซูเม่ = ข้อมูลไม่ครบ</li>
 *   <li>GPA: ต้อง >= เกณฑ์ ไม่ได้กรอก หรือนักศึกษาไม่ยินยอมเปิดเผย GPA = ข้อมูลไม่ครบ
 *       (ไม่ตัดสินจาก GPA ที่ซ่อนไว้ เพื่อไม่ให้บริษัทรู้ว่า GPA สูงหรือต่ำกว่าเกณฑ์โดยนักศึกษาไม่ยินยอม)</li>
 *   <li>สาขา: สาขาในโปรไฟล์ต้องอยู่ในรายการที่รับ ไม่ได้กรอก = ข้อมูลไม่ครบ</li>
 * </ul>
 * เอนจินแค่ "แสดงผล" ไม่เปลี่ยนสถานะใบสมัครเอง บริษัทเป็นผู้ตัดสินใจ
 */
@Service
public class ScreeningService {

    private final JobScreeningCriteriaRepository criteria;
    private final JobSkillRepository jobSkills;
    private final StudentProfileRepository studentProfiles;
    private final ResumeRepository resumes;
    private final ResumeSkillRepository resumeSkills;
    private final MatchService matchService;

    public ScreeningService(JobScreeningCriteriaRepository criteria, JobSkillRepository jobSkills,
                            StudentProfileRepository studentProfiles, ResumeRepository resumes,
                            ResumeSkillRepository resumeSkills, MatchService matchService) {
        this.criteria = criteria;
        this.jobSkills = jobSkills;
        this.studentProfiles = studentProfiles;
        this.resumes = resumes;
        this.resumeSkills = resumeSkills;
        this.matchService = matchService;
    }

    /** คัดกรองด้วยคะแนนปัจจุบันในตาราง matches (ใช้นอกบริบทใบสมัคร) */
    @Transactional(readOnly = true)
    public Result evaluate(Job job, User student) {
        Double live = matchService.matchFor(student.getId(), job.getId()).map(MatchView::getScore).orElse(null);
        return evaluate(job, student, live, false);
    }

    /** คัดกรองผู้สมัคร: เกณฑ์คะแนนใช้ "คะแนน ณ วันที่สมัคร" ที่ล็อกไว้ (null = ใบสมัครนี้ยังไม่ล็อก) */
    @Transactional(readOnly = true)
    public Result evaluate(Job job, User student, Double lockedScore) {
        return evaluate(job, student, lockedScore, true);
    }

    private Result evaluate(Job job, User student, Double score, boolean locked) {
        Optional<JobScreeningCriteria> c = criteria.findByJobId(job.getId());
        List<String> required = jobSkills.findByJobId(job.getId()).stream()
                .filter(JobSkill::isRequired).map(JobSkill::getSkillName).toList();
        List<CriterionResult> items = new ArrayList<>();

        BigDecimal minScore = c.map(JobScreeningCriteria::getMinMatchScore).orElse(null);
        if (minScore != null) items.add(matchScore(score, minScore, locked));
        if (!required.isEmpty()) items.add(requiredSkills(student, required));

        Optional<StudentProfile> profile = studentProfiles.findByUserId(student.getId());
        BigDecimal minGpa = c.map(JobScreeningCriteria::getMinGpa).orElse(null);
        if (minGpa != null) items.add(gpa(profile, minGpa));
        List<String> majors = c.map(JobScreeningCriteria::getRequiredMajors).orElse(List.of());
        if (!majors.isEmpty()) items.add(major(profile, majors));
        LocalDate needFrom = c.map(JobScreeningCriteria::getCoopStart).orElse(null);
        LocalDate needTo = c.map(JobScreeningCriteria::getCoopEnd).orElse(null);
        if (needFrom != null && needTo != null) items.add(coopPeriod(profile, needFrom, needTo));

        return Result.of(items);
    }

    // ---------- เกณฑ์แต่ละข้อ ----------

    private static final java.time.format.DateTimeFormatter TH_DATE =
            java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.forLanguageTag("th-TH"));

    private static String thai(LocalDate d) {
        return TH_DATE.format(java.time.chrono.ThaiBuddhistDate.from(d));
    }

    /** ช่วงฝึกสหกิจ: ช่วงที่นักศึกษาว่างต้องครอบคลุมช่วงที่บริษัทต้องการทั้งหมด ไม่ได้กรอกวัน = ข้อมูลไม่ครบ */
    private CriterionResult coopPeriod(Optional<StudentProfile> profile, LocalDate from, LocalDate to) {
        String need = thai(from) + " – " + thai(to);
        LocalDate s = profile.map(StudentProfile::getCoopStart).orElse(null);
        LocalDate e = profile.map(StudentProfile::getCoopEnd).orElse(null);
        if (s == null || e == null) {
            return new CriterionResult(Criterion.COOP_PERIOD, Outcome.INCOMPLETE,
                    "นักศึกษายังไม่ได้กรอกช่วงที่ฝึกสหกิจได้ (บริษัทต้องการ " + need + ")");
        }
        String have = thai(s) + " – " + thai(e);
        return !s.isAfter(from) && !e.isBefore(to)
                ? new CriterionResult(Criterion.COOP_PERIOD, Outcome.PASS, "ว่าง " + have + " ครอบคลุมช่วง " + need)
                : new CriterionResult(Criterion.COOP_PERIOD, Outcome.FAIL, "ว่าง " + have + " ไม่ครอบคลุมช่วง " + need);
    }

    /** เกณฑ์คะแนนขั้นต่ำใช้ "คะแนน ณ วันที่สมัคร" ที่ล็อกไว้ ใบสมัครที่ยังไม่ล็อก = ข้อมูลไม่ครบ */
    private CriterionResult matchScore(Double score, BigDecimal min, boolean locked) {
        String need = pct(min);
        if (score == null) {
            return new CriterionResult(Criterion.MIN_MATCH_SCORE, Outcome.INCOMPLETE, locked
                    ? "ใบสมัครนี้ยังไม่ล็อกคะแนน ณ วันที่สมัคร (ส่งก่อนเริ่มล็อกคะแนน หรือระบบ NLP ไม่พร้อมตอนสมัคร) เกณฑ์ " + need
                    : "ยังไม่มีคะแนนความสอดคล้อง (ยังไม่มีเรซูเม่หรือยังไม่ได้คำนวณ) เกณฑ์ " + need);
        }
        String have = pct(BigDecimal.valueOf(score));
        String label = locked ? "คะแนน ณ วันที่สมัคร " : "คะแนน ";
        return BigDecimal.valueOf(score).compareTo(min) >= 0
                ? new CriterionResult(Criterion.MIN_MATCH_SCORE, Outcome.PASS, label + have + " ถึงเกณฑ์ " + need)
                : new CriterionResult(Criterion.MIN_MATCH_SCORE, Outcome.FAIL, label + have + " ต่ำกว่าเกณฑ์ " + need);
    }

    private CriterionResult requiredSkills(User student, List<String> required) {
        Optional<Resume> resume = resumes.findByUserId(student.getId());
        if (resume.isEmpty()) {
            return new CriterionResult(Criterion.REQUIRED_SKILLS, Outcome.INCOMPLETE,
                    "ยังไม่มีเรซูเม่ ตรวจทักษะบังคับไม่ได้ (" + String.join(", ", required) + ")");
        }
        Set<String> have = resumeSkills.findByResumeId(resume.get().getId()).stream()
                .map(ResumeSkill::getSkillName).map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        List<String> missing = required.stream().filter(r -> !have.contains(r.toLowerCase(Locale.ROOT))).toList();
        return missing.isEmpty()
                ? new CriterionResult(Criterion.REQUIRED_SKILLS, Outcome.PASS,
                        "มีทักษะบังคับครบ " + required.size() + " ทักษะ")
                : new CriterionResult(Criterion.REQUIRED_SKILLS, Outcome.FAIL,
                        "ขาดทักษะบังคับ " + missing.size() + " จาก " + required.size() + ": " + String.join(", ", missing));
    }

    private CriterionResult gpa(Optional<StudentProfile> profile, BigDecimal min) {
        String need = min.setScale(2).toPlainString();
        BigDecimal gpa = profile.map(StudentProfile::getGpa).orElse(null);
        if (gpa == null) {
            return new CriterionResult(Criterion.MIN_GPA, Outcome.INCOMPLETE, "นักศึกษายังไม่ได้กรอก GPA (เกณฑ์ " + need + ")");
        }
        if (!profile.get().isGpaVisible()) {
            return new CriterionResult(Criterion.MIN_GPA, Outcome.INCOMPLETE,
                    "นักศึกษาไม่ได้เปิดเผย GPA ให้บริษัท (เกณฑ์ " + need + ")");
        }
        String have = gpa.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        return gpa.compareTo(min) >= 0
                ? new CriterionResult(Criterion.MIN_GPA, Outcome.PASS, "GPA " + have + " ถึงเกณฑ์ " + need)
                : new CriterionResult(Criterion.MIN_GPA, Outcome.FAIL, "GPA " + have + " ต่ำกว่าเกณฑ์ " + need);
    }

    private CriterionResult major(Optional<StudentProfile> profile, List<String> accepted) {
        String major = profile.map(StudentProfile::getMajor).map(String::trim).orElse("");
        if (major.isEmpty()) {
            return new CriterionResult(Criterion.MAJOR, Outcome.INCOMPLETE, "นักศึกษายังไม่ได้กรอกสาขาวิชา");
        }
        return accepted.contains(major)
                ? new CriterionResult(Criterion.MAJOR, Outcome.PASS, "สาขา " + major + " อยู่ในสาขาที่รับ")
                : new CriterionResult(Criterion.MAJOR, Outcome.FAIL,
                        "สาขา " + major + " ไม่อยู่ในสาขาที่รับ (" + String.join(", ", accepted) + ")");
    }

    /** 50 -> "50%", 62.5 -> "62.5%" */
    private static String pct(BigDecimal v) {
        BigDecimal r = v.setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
        return (r.scale() < 0 ? r.setScale(0) : r).toPlainString() + "%";
    }
}
