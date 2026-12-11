/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/AdminService.java
 * หน้าที่: งานของผู้ดูแลระบบ: สถิติภาพรวม, อนุมัติบริษัท, ระงับ/เปิดบัญชี
 * เรียกใช้: UserRepository, CompanyProfileRepository, JobRepository, JobApplicationRepository,
 *     MatchRepository, NlpClient, ErrorLogService
 * ถูกเรียกโดย: AdminController
 */
package com.workmatch.service;

import com.workmatch.dto.Views.AdminOverview;
import com.workmatch.dto.Views.CompanyVerificationItem;
import com.workmatch.dto.Views.MonthCount;
import com.workmatch.dto.Views.UserItem;
import com.workmatch.entity.ApplicationStatus;
import com.workmatch.entity.CompanyProfile;
import com.workmatch.entity.Role;
import com.workmatch.entity.User;
import com.workmatch.entity.VerificationStatus;
import com.workmatch.nlp.NlpClient;
import com.workmatch.entity.Job;
import com.workmatch.entity.Resume;
import com.workmatch.repository.BookmarkRepository;
import com.workmatch.repository.CompanyProfileRepository;
import com.workmatch.repository.JobScreeningCriteriaRepository;
import com.workmatch.repository.JobSkillRepository;
import com.workmatch.repository.ResumeRepository;
import com.workmatch.repository.ResumeSkillRepository;
import com.workmatch.repository.StoredFileRepository;
import com.workmatch.repository.StudentProfileRepository;
import com.workmatch.repository.JobApplicationRepository;
import com.workmatch.repository.JobRepository;
import com.workmatch.repository.MatchRepository;
import com.workmatch.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.regex.Pattern;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** งานของผู้ดูแลระบบ (เอกสาร 1.4.3): ภาพรวม (รูปที่ 48), อนุมัติสถานประกอบการ (รูปที่ 49), จัดการบัญชีผู้ใช้ */
@Service
public class AdminService {

    private static final Locale TH = Locale.forLanguageTag("th-TH");

    private final UserRepository users;
    private final CompanyProfileRepository companyProfiles;
    private final JobRepository jobs;
    private final JobApplicationRepository applications;
    private final MatchRepository matches;
    private final NlpClient nlpClient;
    private final ErrorLogService errorLogs;
    private final RegistrationService registration;
    private final BookmarkRepository bookmarks;
    private final StudentProfileRepository studentProfiles;
    private final ResumeRepository resumes;
    private final ResumeSkillRepository resumeSkills;
    private final com.workmatch.repository.SkillSuggestionRepository suggestions;
    private final JobSkillRepository jobSkills;
    private final JobScreeningCriteriaRepository criteria;
    private final StoredFileRepository storedFiles;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public AdminService(UserRepository users, CompanyProfileRepository companyProfiles, JobRepository jobs,
                        JobApplicationRepository applications, MatchRepository matches, NlpClient nlpClient,
                        ErrorLogService errorLogs, RegistrationService registration, BookmarkRepository bookmarks,
                        StudentProfileRepository studentProfiles, ResumeRepository resumes,
                        ResumeSkillRepository resumeSkills, JobSkillRepository jobSkills,
                        JobScreeningCriteriaRepository criteria, StoredFileRepository storedFiles,
                        com.workmatch.repository.SkillSuggestionRepository suggestions) {
        this.suggestions = suggestions;
        this.registration = registration;
        this.bookmarks = bookmarks;
        this.studentProfiles = studentProfiles;
        this.resumes = resumes;
        this.resumeSkills = resumeSkills;
        this.jobSkills = jobSkills;
        this.criteria = criteria;
        this.storedFiles = storedFiles;
        this.users = users;
        this.companyProfiles = companyProfiles;
        this.jobs = jobs;
        this.applications = applications;
        this.matches = matches;
        this.nlpClient = nlpClient;
        this.errorLogs = errorLogs;
    }

    @Transactional(readOnly = true)
    public AdminOverview overview() {
        // จำนวนใบสมัครรายเดือน 6 เดือนล่าสุด (กราฟแท่งในหน้า System Overview)
        YearMonth now = YearMonth.now();
        YearMonth from = now.minusMonths(5);
        Map<YearMonth, Long> byMonth = applications.findAppliedSince(from.atDay(1).atStartOfDay()).stream()
                .collect(Collectors.groupingBy(YearMonth::from, Collectors.counting()));
        long max = byMonth.values().stream().mapToLong(Long::longValue).max().orElse(0);
        List<MonthCount> months = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            YearMonth m = from.plusMonths(i);
            long c = byMonth.getOrDefault(m, 0L);
            String label = m.getMonth().getDisplayName(TextStyle.SHORT, TH) + " " + (m.getYear() + 543) % 100;
            months.add(new MonthCount(label, c, max == 0 ? 0 : (int) Math.round(c * 100.0 / max)));
        }
        return new AdminOverview(
                users.countByRole(Role.STUDENT),
                companyProfiles.countByVerificationStatus(VerificationStatus.APPROVED),
                jobs.countOpenJobs(),
                applications.countByStatus(ApplicationStatus.ACCEPTED),
                users.countByRole(Role.COMPANY),
                companyProfiles.countByVerificationStatus(VerificationStatus.PENDING),
                applications.count(),
                matches.count(),
                matches.averageScore(),
                nlpClient.isHealthy(),
                errorLogs.countSince(LocalDateTime.now().minusDays(7)),
                months);
    }

    /** คำขอยืนยันตัวตนทั้งหมด (รออนุมัติขึ้นก่อน แล้วตามวันที่ส่ง) */
    @Transactional(readOnly = true)
    public List<CompanyVerificationItem> verificationRequests() {
        return companyProfiles.findSubmitted().stream()
                .sorted((a, b) -> Boolean.compare(b.getVerificationStatus() == VerificationStatus.PENDING,
                        a.getVerificationStatus() == VerificationStatus.PENDING))
                .map(p -> new CompanyVerificationItem(p.getUser().getId(), p.getUser().getDisplayName(), p.getTaxId(),
                        p.getSubmittedAt(), p.getDocumentFileId(), p.getVerificationStatus(), p.getReviewedBy(),
                        p.getReviewedAt()))
                .toList();
    }

    @Transactional
    public void review(Long companyUserId, boolean approve, User admin) {
        CompanyProfile p = companyProfiles.findByUserId(companyUserId)
                .orElseThrow(() -> new IllegalArgumentException("ไม่พบข้อมูลสถานประกอบการ"));
        if (p.getVerificationStatus() == VerificationStatus.NONE) {
            throw new IllegalArgumentException("สถานประกอบการนี้ยังไม่ได้ส่งเอกสาร");
        }
        p.setVerificationStatus(approve ? VerificationStatus.APPROVED : VerificationStatus.REJECTED);
        p.setReviewedAt(LocalDateTime.now());
        p.setReviewedBy(admin.getDisplayName());
        companyProfiles.save(p);
    }

    /** เอกสาร ภ.พ.20 ของบริษัทที่ส่งคำขอ (ใช้เปิดดูในหน้าอนุมัติ) */
    @Transactional(readOnly = true)
    public Long documentOf(Long companyUserId) {
        return companyProfiles.findByUserId(companyUserId).map(CompanyProfile::getDocumentFileId).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<UserItem> usersList() {
        return users.findAllByOrderByCreatedAtDesc().stream()
                .map(u -> new UserItem(u.getId(), u.getDisplayName(), u.getEmail(), u.getRole().name(), u.isEnabled(),
                        u.getCreatedAt()))
                .toList();
    }

    /** ระงับ/เปิดใช้งานบัญชี (ระงับบัญชีผู้ดูแลระบบไม่ได้ เพื่อกันล็อกตัวเองออก) */
    @Transactional
    public boolean toggleEnabled(Long userId) {
        User u = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("ไม่พบผู้ใช้"));
        if (u.getRole() == Role.ADMIN) throw new IllegalArgumentException("ระงับบัญชีผู้ดูแลระบบไม่ได้");
        u.setEnabled(!u.isEnabled());
        users.save(u);
        return u.isEnabled();
    }

    // ---------- จัดการผู้ใช้: เพิ่ม / แก้ไข / ลบ ----------

    /**
     * เพิ่มบัญชีโดยผู้ดูแล: ผู้ดูแลตั้งรหัสเริ่มต้น เก็บแบบ hash เหมือนการสมัครปกติ (ไม่เก็บ/แสดงรหัสเดิมอีก)
     * นักศึกษา/บริษัทที่สร้างด้วยวิธีนี้ยังไม่มีข้อมูลโปรไฟล์ ผู้ใช้กรอกเองตอนเข้าระบบ
     */
    @Transactional
    public User createUser(String displayName, String email, String password, String role) {
        if ("ADMIN".equals(role)) return registration.createAdmin(displayName == null ? "" : displayName.trim(), email, password);
        return registration.register(displayName, email, password, role);
    }

    /** แก้ชื่อที่แสดงและอีเมล (บัญชีผู้ดูแลระบบแก้ผ่านหน้านี้ไม่ได้) */
    @Transactional
    public void updateUser(Long userId, String displayName, String email) {
        User u = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("ไม่พบผู้ใช้"));
        if (u.getRole() == Role.ADMIN) throw new IllegalArgumentException("แก้ข้อมูลบัญชีผู้ดูแลระบบจากหน้านี้ไม่ได้");
        String name = displayName == null ? "" : displayName.trim();
        String mail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) throw new IllegalArgumentException("กรุณากรอกชื่อที่แสดง");
        if (name.length() > 150) throw new IllegalArgumentException("ชื่อยาวเกิน 150 ตัวอักษร");
        if (!EMAIL.matcher(mail).matches() || mail.length() > 255) throw new IllegalArgumentException("รูปแบบอีเมลไม่ถูกต้อง");
        if (!mail.equals(u.getEmail()) && users.existsByEmail(mail)) throw new IllegalArgumentException("อีเมลนี้ถูกใช้แล้ว");
        u.setDisplayName(name);
        u.setEmail(mail);
        users.save(u);
    }

    @Transactional(readOnly = true)
    public User userById(Long userId) {
        return users.findById(userId).orElseThrow(() -> new IllegalArgumentException("ไม่พบผู้ใช้"));
    }

    /** จำนวนใบสมัครที่จะหายไปหรือที่ขวางการลบ (ใช้แสดงในหน้ายืนยัน) */
    @Transactional(readOnly = true)
    public long applicationCountFor(User u) {
        return u.getRole() == Role.COMPANY ? applications.countByJobCompanyId(u.getId())
                : applications.findForStudent(u.getId()).size();
    }

    /**
     * ลบบัญชีถาวร ทุกขั้นอยู่ใน transaction เดียว ถ้าขั้นใดพังจะย้อนกลับทั้งหมด
     * ห้ามลบบัญชีผู้ดูแลและห้ามลบตัวเอง
     * นักศึกษา: ลบโปรไฟล์ เรซูเม่ ทักษะ ผลจับคู่ ใบสมัคร งานที่บันทึก และไฟล์ของเขา
     * บริษัท: ถ้ามีใบสมัครในประกาศของบริษัท ห้ามลบ (ให้ใช้การระงับ) ถ้าไม่มี ลบประกาศและข้อมูลของบริษัทพร้อมกัน
     */
    @Transactional
    public void deleteUser(Long userId, User actingAdmin) {
        User u = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("ไม่พบผู้ใช้"));
        if (u.getRole() == Role.ADMIN) throw new IllegalArgumentException("ลบบัญชีผู้ดูแลระบบไม่ได้");
        if (actingAdmin != null && actingAdmin.getId().equals(u.getId())) throw new IllegalArgumentException("ลบบัญชีของตัวเองไม่ได้");
        if (u.getRole() == Role.COMPANY) {
            long apps = applications.countByJobCompanyId(u.getId());
            if (apps > 0) {
                throw new IllegalArgumentException("ลบบริษัทนี้ไม่ได้ เพราะมีใบสมัคร " + apps + " ใบในประกาศของบริษัท ให้ใช้การระงับบัญชีแทน");
            }
            for (Job job : jobs.findByCompanyId(u.getId())) {
                bookmarks.deleteByJobId(job.getId());
                matches.deleteByJobId(job.getId());
                criteria.deleteByJobId(job.getId());
                jobSkills.deleteByJobId(job.getId());
                jobs.delete(job);
            }
            companyProfiles.findByUserId(u.getId()).ifPresent(companyProfiles::delete);
        } else {
            bookmarks.deleteByStudentId(u.getId());
            applications.deleteByStudentId(u.getId());
            resumes.findByUserId(u.getId()).ifPresent((Resume r) -> {
                matches.deleteByResumeId(r.getId());
                resumeSkills.deleteByResumeId(r.getId());
                suggestions.deleteByResumeId(r.getId()); // ข้อเสนอ soft skill ของเรซูเม่นี้ (ธุรกรรมเดียวกัน)
                resumes.delete(r);
            });
            studentProfiles.findByUserId(u.getId()).ifPresent(studentProfiles::delete);
        }
        storedFiles.deleteByOwnerId(u.getId());
        users.delete(u);
        users.flush();
    }

    @SuppressWarnings("unused")
    private static <T> Map<Long, T> byId(List<T> list, Function<T, Long> id) {
        return list.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
