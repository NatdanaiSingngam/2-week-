/*
 * ==== Workmatch · Backend · Controller (รับคำขอจากเบราว์เซอร์) ====
 * ไฟล์: backend/src/main/java/com/workmatch/controller/JobController.java
 * หน้าที่: หน้าบริษัทฝั่งประกาศงาน: ภาพรวม, จัดการประกาศ, สร้าง/แก้ไข/ลบ, เปลี่ยนสถานะ, ดูผู้สมัครที่จับคู่ได้, ดาวน์โหลด CSV
 * URL ที่รับ: GET /company/jobs, GET /company/postings, GET /company/jobs/new, POST /company/jobs,
 *     GET /company/jobs/{id}/edit, POST /company/jobs/{id}, POST /company/jobs/{id}/status,
 *     POST /company/jobs/{id}/delete, GET /company/jobs/{id}, GET /company/jobs/{id}/applicants.csv,
 *     GET /company/jobs/{id}/criteria, POST /company/jobs/{id}/criteria (เกณฑ์คัดกรอง UC-32)
 * แสดงผลที่หน้า: frontend/templates/company/job-detail.html, frontend/templates/company/job-form.html,
 *     frontend/templates/company/jobs.html, frontend/templates/company/postings.html, frontend/templates/company/criteria.html
 * เรียกใช้: JobService, MatchService, CurrentUserService, JobPostingService, ApplicationService,
 *     DictionaryService
 * ถูกเรียกโดย: JobNotFoundException
 */
package com.workmatch.controller;

import com.workmatch.dto.Views.ApplicantItem;
import com.workmatch.dto.Views.JobInput;
import com.workmatch.entity.ApplicationStatus;
import com.workmatch.entity.JobStatus;
import com.workmatch.entity.User;
import com.workmatch.exception.JobNotFoundException;
import com.workmatch.nlp.NlpUnavailableException;
import com.workmatch.service.ApplicationService;
import com.workmatch.service.CurrentUserService;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.JobPostingService;
import com.workmatch.service.JobService;
import com.workmatch.service.MatchService;
import com.workmatch.service.Majors;
import com.workmatch.service.ScreeningCriteriaService;
import com.workmatch.service.ScreeningCriteriaService.CriteriaInput;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * หน้าของสถานประกอบการตามเอกสาร: ภาพรวม (รูปที่ 47), จัดการประกาศงาน (รูปที่ 44),
 * สร้าง/แก้ไขประกาศ (รูปที่ 44 ฟอร์ม), ผู้สมัครของประกาศแยกตามสถานะ + ส่งออก CSV (รูปที่ 45)
 */
@Controller
public class JobController {

    private static final Logger log = LoggerFactory.getLogger(JobController.class);

    private final JobService jobService;
    private final MatchService matchService;
    private final CurrentUserService currentUserService;
    private final JobPostingService jobPostingService;
    private final ApplicationService applicationService;
    private final DictionaryService dictionary;
    private final ScreeningCriteriaService screening;

    public JobController(JobService jobService, MatchService matchService, CurrentUserService currentUserService,
                         JobPostingService jobPostingService, ApplicationService applicationService,
                         DictionaryService dictionary, ScreeningCriteriaService screening) {
        this.jobService = jobService;
        this.matchService = matchService;
        this.currentUserService = currentUserService;
        this.jobPostingService = jobPostingService;
        this.applicationService = applicationService;
        this.dictionary = dictionary;
        this.screening = screening;
    }

    /** ฟอร์มเกณฑ์คัดกรองของประกาศ (A04 UC-32, รูป 56): เปิดได้เฉพาะบริษัทเจ้าของประกาศ */
    @GetMapping("/company/jobs/{id}/criteria")
    public String criteria(@PathVariable Long id, Model model) {
        var view = screening.forCompany(currentUserService.getCurrentUser(), id);
        return criteriaForm(model, view, view.toInput(), null);
    }

    @PostMapping("/company/jobs/{id}/criteria")
    public String saveCriteria(@PathVariable Long id,
                               @RequestParam(required = false) String minMatchScore,
                               @RequestParam(required = false) String minGpa,
                               @RequestParam(name = "requiredMajor", required = false) List<String> requiredMajor,
                               @RequestParam(required = false) String coopStart,
                         @RequestParam(required = false) String coopEnd,
                         @RequestParam(name = "requiredSkills", required = false) List<String> requiredSkills,
                               Model model, RedirectAttributes redirect) {
        User company = currentUserService.getCurrentUser();
        CriteriaInput input = new CriteriaInput(minMatchScore, minGpa, requiredMajor == null ? List.of() : requiredMajor, coopStart, coopEnd,
                requiredSkills == null ? List.of() : requiredSkills);
        try {
            screening.save(company, id, input);
        } catch (IllegalArgumentException e) {
            // ค่าผิด = ไม่บันทึก แสดงฟอร์มเดิมพร้อมค่าที่กรอกและข้อความเตือน
            return criteriaForm(model, screening.forCompany(company, id), input, e.getMessage());
        }
        redirect.addFlashAttribute("message", "บันทึกเกณฑ์คัดกรองแล้ว");
        return "redirect:/company/jobs/" + id + "/criteria";
    }

    private String criteriaForm(Model model, ScreeningCriteriaService.CriteriaView view, CriteriaInput input, String error) {
        model.addAttribute("job", view);
        model.addAttribute("f", input);
        model.addAttribute("majors", Majors.ALL);
        if (error != null) model.addAttribute("error", error);
        return "company/criteria";
    }

    /** หน้าหลักบริษัท: jobs (รายการเดิม) + overview (สถิติและประกาศล่าสุด) */
    @GetMapping("/company/jobs")
    public String list(Model model) {
        User company = currentUserService.getCurrentUser();
        model.addAttribute("jobs", jobService.listJobs(company));
        model.addAttribute("overview", jobPostingService.overview(company));
        // ผลคัดกรองแยกดูที่หน้าตำแหน่งงานแต่ละตำแหน่ง (GET /company/jobs/{id}) หน้าหลักเหลือแค่คอลัมน์ "ผ่านเกณฑ์" ต่อประกาศ
        List<ApplicantItem> all = applicationService.forCompany(company, null);
        model.addAttribute("passByJob", all.stream()
                .filter(a -> ApplicationService.matchesScreen(a, "PASS"))
                .collect(java.util.stream.Collectors.groupingBy(ApplicantItem::jobId, java.util.stream.Collectors.counting())));
        // ประกาศที่ตั้งเกณฑ์แล้ว (ดูจากผู้สมัครที่ได้ผลคัดกรองจริง) ใช้แยก "ยังไม่ตั้งเกณฑ์" ออกจาก "ผ่าน 0 คน"
        model.addAttribute("criteriaJobIds", all.stream()
                .filter(a -> a.screening().overall() != com.workmatch.dto.Screening.Outcome.NO_CRITERIA)
                .map(ApplicantItem::jobId).collect(java.util.stream.Collectors.toSet()));
        return "company/jobs";
    }

    @GetMapping("/company/postings")
    public String postings(Model model) {
        model.addAttribute("rows", jobPostingService.companyJobs(currentUserService.getCurrentUser()));
        return "company/postings";
    }

    @GetMapping("/company/jobs/new")
    public String newForm(Model model) {
        return form(model, JobInput.empty(), null, CriteriaInput.empty());
    }

    @PostMapping("/company/jobs")
    public String create(@RequestParam(required = false) String title,
                         @RequestParam(required = false) String description,
                         @RequestParam(required = false) String compensation,
                         @RequestParam(required = false) String workSchedule,
                         @RequestParam(required = false) String accommodation,
                         @RequestParam(required = false) String transport,
                         @RequestParam(required = false) String location,
                         @RequestParam(required = false) String workMode,
                         @RequestParam(required = false) String openings,
                         @RequestParam(required = false) String deadline,
                         @RequestParam(name = "skills", required = false) List<String> skills,
                         @RequestParam(defaultValue = "false") boolean skillsEdited,
                         @RequestParam(required = false) String action,
                         @RequestParam(required = false) String minMatchScore,
                         @RequestParam(required = false) String minGpa,
                         @RequestParam(name = "requiredMajor", required = false) List<String> requiredMajor,
                         @RequestParam(required = false) String coopStart,
                         @RequestParam(required = false) String coopEnd,
                         @RequestParam(name = "requiredSkills", required = false) List<String> requiredSkills,
                         @RequestParam(defaultValue = "false") boolean criteriaIncluded,
                         Model model, RedirectAttributes redirect) {
        User company = currentUserService.getCurrentUser();
        JobInput input = new JobInput(title, description, compensation, workSchedule, accommodation, transport,
                skills == null ? List.of() : skills, "draft".equals(action),
                location, workMode, openings, deadline, skillsEdited);
        CriteriaInput crit = new CriteriaInput(minMatchScore, minGpa, requiredMajor == null ? List.of() : requiredMajor, coopStart, coopEnd,
                requiredSkills == null ? List.of() : requiredSkills);
        Long id;
        try {
            id = jobPostingService.create(company, input, criteriaIncluded ? crit : null);
        } catch (NlpUnavailableException | IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return form(model, input, null, crit);
        }
        afterSave(id, input, redirect, input.draft() ? "บันทึกแบบร่างแล้ว" : "เผยแพร่ประกาศงานแล้ว");
        return "redirect:/company/jobs/" + id;
    }

    /** ปุ่ม "สกัดทักษะ" ในฟอร์มประกาศงาน: ตอบ JSON ให้ดูก่อน ยังไม่บันทึก */
    @PostMapping("/company/jobs/extract-skills")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> extractSkills(@RequestParam(required = false) String description) {
        try {
            return ResponseEntity.ok(Map.of("skills", jobPostingService.previewSkills(description)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (NlpUnavailableException e) {
            return ResponseEntity.status(503).body(Map.of("error", NlpUnavailableException.MESSAGE));
        }
    }

    @GetMapping("/company/jobs/{id}/edit")
    public String editForm(@PathVariable Long id, Model model) {
        User company = currentUserService.getCurrentUser();
        return form(model, jobPostingService.inputFor(company, id), id, screening.forCompany(company, id).toInput());
    }

    @PostMapping("/company/jobs/{id}")
    public String update(@PathVariable Long id,
                         @RequestParam(required = false) String title,
                         @RequestParam(required = false) String description,
                         @RequestParam(required = false) String compensation,
                         @RequestParam(required = false) String workSchedule,
                         @RequestParam(required = false) String accommodation,
                         @RequestParam(required = false) String transport,
                         @RequestParam(required = false) String location,
                         @RequestParam(required = false) String workMode,
                         @RequestParam(required = false) String openings,
                         @RequestParam(required = false) String deadline,
                         @RequestParam(name = "skills", required = false) List<String> skills,
                         @RequestParam(defaultValue = "false") boolean skillsEdited,
                         @RequestParam(required = false) String action,
                         @RequestParam(required = false) String minMatchScore,
                         @RequestParam(required = false) String minGpa,
                         @RequestParam(name = "requiredMajor", required = false) List<String> requiredMajor,
                         @RequestParam(required = false) String coopStart,
                         @RequestParam(required = false) String coopEnd,
                         @RequestParam(name = "requiredSkills", required = false) List<String> requiredSkills,
                         @RequestParam(defaultValue = "false") boolean criteriaIncluded,
                         Model model, RedirectAttributes redirect) {
        JobInput input = new JobInput(title, description, compensation, workSchedule, accommodation, transport,
                skills == null ? List.of() : skills, "draft".equals(action),
                location, workMode, openings, deadline, skillsEdited);
        CriteriaInput crit = new CriteriaInput(minMatchScore, minGpa, requiredMajor == null ? List.of() : requiredMajor, coopStart, coopEnd,
                requiredSkills == null ? List.of() : requiredSkills);
        try {
            jobPostingService.update(currentUserService.getCurrentUser(), id, input, criteriaIncluded ? crit : null);
        } catch (NlpUnavailableException | IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return form(model, input, id, crit);
        }
        afterSave(id, input, redirect, input.draft() ? "บันทึกแบบร่างแล้ว" : "บันทึกการแก้ไขแล้ว");
        return "redirect:/company/jobs/" + id;
    }

    @PostMapping("/company/jobs/{id}/status")
    public String status(@PathVariable Long id, @RequestParam String status, RedirectAttributes redirect) {
        JobStatus s = JobStatus.valueOf(status);
        jobPostingService.setStatus(currentUserService.getCurrentUser(), id, s);
        if (s == JobStatus.OPEN) recalculate(id, redirect);
        redirect.addFlashAttribute("message", "เปลี่ยนสถานะเป็น \"" + s.getLabel() + "\" แล้ว");
        return "redirect:/company/postings";
    }

    @PostMapping("/company/jobs/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirect) {
        jobPostingService.delete(currentUserService.getCurrentUser(), id);
        redirect.addFlashAttribute("message", "ลบประกาศงานแล้ว");
        return "redirect:/company/postings";
    }

    @GetMapping("/company/jobs/{id}")
    public String detail(@PathVariable Long id, @RequestParam(required = false) String tab,
                         @RequestParam(required = false) String screen, Model model,
                         HttpServletResponse response) {
        User company = currentUserService.getCurrentUser();
        // getJobDetail ตรวจว่าเป็นประกาศของบริษัทนี้ก่อน แล้วค่อยดึงผู้สมัคร
        try {
            model.addAttribute("job", jobService.getJobDetail(company, id));
        } catch (JobNotFoundException e) {
            // ไม่มีประกาศนี้ หรือเป็นของบริษัทอื่น: ตอบ 404 แต่ใช้หน้า job-detail ส่วน job == null
            // ("ไม่พบตำแหน่งงาน" + ปุ่มกลับไปรายการตำแหน่ง) ไม่ส่งข้อมูลงานหรือผู้สมัครใด ๆ ออกไป (TODO ข้อ 3)
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return "company/job-detail";
        }
        // applications = ผู้ที่กดสมัครจริง แยกตามสถานะ (แท็บเริ่มต้น = รอพิจารณา)
        List<ApplicantItem> applications = applicationService.forJob(company, id);
        String current = tab;
        if (current == null || java.util.Arrays.stream(ApplicationStatus.values()).noneMatch(st -> st.name().equals(tab))) {
            current = "PENDING"; // ไม่ระบุ หรือแท็บที่ไม่มีแล้ว (เช่นลิงก์เก่า ?tab=RECOMMENDED) -> รอพิจารณา
        }
        final String selected = current;
        final String screenFilter = ApplicationService.screenFilter(screen);
        List<ApplicantItem> inTab = applications.stream().filter(a -> a.status().name().equals(selected)).toList();
        model.addAttribute("applications",
                inTab.stream().filter(a -> ApplicationService.matchesScreen(a, screenFilter)).toList());
        model.addAttribute("counts", ApplicationService.countByStatus(applications));
        model.addAttribute("statuses", ApplicationStatus.values());
        model.addAttribute("tab", selected);
        // ตัวกรองผลคัดกรอง (ผ่านทุกเกณฑ์ / ไม่ผ่าน / ข้อมูลไม่ครบ / Shortlist) นับภายในแท็บสถานะที่เลือก
        model.addAttribute("screen", screenFilter);
        model.addAttribute("screenFilters", ApplicationService.SCREEN_FILTERS);
        model.addAttribute("screenCounts", ApplicationService.countByScreening(inTab));
        model.addAttribute("tabTotal", inTab.size());
        // ผลคัดกรองของตำแหน่งนี้ (ทุกสถานะรวมกัน) + เกณฑ์ที่ตั้งไว้ แสดงเป็นสรุปบนหัวหน้า
        model.addAttribute("jobScreenCounts", ApplicationService.countByScreening(applications));
        model.addAttribute("jobTotal", applications.size());
        model.addAttribute("criteria", screening.forCompany(company, id));
        model.addAttribute("jobStatus", jobPostingService.companyJobs(company).stream()
                .filter(r -> r.id().equals(id)).map(r -> r.status()).findFirst().orElse(JobStatus.OPEN));
        return "company/job-detail";
    }

    /** ส่งออกรายชื่อผู้สมัครเป็น CSV (รูปที่ 45 ปุ่ม "ส่งออกข้อมูล (CSV)") */
    @GetMapping("/company/jobs/{id}/applicants.csv")
    public ResponseEntity<byte[]> csv(@PathVariable Long id) {
        String csv = applicationService.csv(currentUserService.getCurrentUser(), id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("applicants-job-" + id + ".csv").build().toString())
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    /** ฟอร์มประกาศงาน + ส่วนเกณฑ์คัดกรองในหน้าเดียวกัน (criteria = ค่าตั้งต้นของส่วนเกณฑ์) */
    private String form(Model model, JobInput input, Long editingId, CriteriaInput criteria) {
        model.addAttribute("form", input);
        model.addAttribute("criteria", criteria);
        model.addAttribute("majors", Majors.ALL);
        model.addAttribute("editingId", editingId);
        model.addAttribute("dictionarySkills", dictionary.activeSkills());
        return "company/job-form";
    }

    private void afterSave(Long id, JobInput input, RedirectAttributes redirect, String message) {
        redirect.addFlashAttribute("message", message);
        if (!input.draft()) recalculate(id, redirect);
    }

    // จับคู่กับ resume ทุกฉบับ ถ้าพังให้เก็บ log เท่านั้น ประกาศงานที่บันทึกแล้วไม่หาย
    private void recalculate(Long id, RedirectAttributes redirect) {
        try {
            jobPostingService.recalculate(id);
        } catch (RuntimeException e) {
            log.warn("คำนวณคะแนนจับคู่ไม่สำเร็จ (job {})", id, e);
            redirect.addFlashAttribute("error", "บันทึกประกาศแล้ว แต่ยังคำนวณคะแนนจับคู่ไม่ได้ ลองบันทึกอีกครั้งภายหลัง");
        }
    }
}
