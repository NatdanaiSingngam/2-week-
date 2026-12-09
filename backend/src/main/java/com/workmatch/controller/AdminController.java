/*
 * ==== Workmatch · Backend · Controller (รับคำขอจากเบราว์เซอร์) ====
 * ไฟล์: backend/src/main/java/com/workmatch/controller/AdminController.java
 * หน้าที่: หน้าผู้ดูแลระบบ: ภาพรวม, อนุมัติบริษัท, พจนานุกรมทักษะ, คำพ้อง, บันทึกข้อผิดพลาด, จัดการผู้ใช้
 * URL ที่รับ: GET /admin, GET /admin/companies, POST /admin/companies/{userId}/review,
 *     GET /admin/companies/{userId}/document, GET /admin/skills, POST /admin/skills,
 *     POST /admin/skills/{id}, POST /admin/skills/{id}/toggle, POST /admin/skills/{id}/delete,
 *     GET /admin/synonyms, POST /admin/synonyms, POST /admin/synonyms/{id}, POST /admin/synonyms/{id}/delete,
 *     GET /admin/logs, GET /admin/users, POST /admin/users, POST /admin/users/{id}, POST /admin/users/{id}/toggle,
 *     GET /admin/users/{id}/delete (หน้ายืนยัน), POST /admin/users/{id}/delete,
 *     POST /admin/skills/reextract (สกัดทักษะเรซูเม่ใหม่ทั้งหมด), POST /admin/files/cleanup (ลบไฟล์ PDF ที่ค้าง)
 * แสดงผลที่หน้า: frontend/templates/admin/companies.html, frontend/templates/admin/logs.html,
 *     frontend/templates/admin/overview.html, frontend/templates/admin/skills.html,
 *     frontend/templates/admin/synonyms.html, frontend/templates/admin/users.html
 * เรียกใช้: AdminService, DictionaryService, ErrorLogService, FileStorageService, CurrentUserService
 */
package com.workmatch.controller;

import com.workmatch.service.MatchService;
import com.workmatch.service.SkillReextractService;
import com.workmatch.service.StoredFileCleanupService;
import com.workmatch.nlp.NlpUnavailableException;

import com.workmatch.service.AdminService;
import com.workmatch.service.CurrentUserService;
import com.workmatch.service.DictionaryService;
import com.workmatch.service.ErrorLogService;
import com.workmatch.service.FileStorageService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * หน้าผู้ดูแลระบบ (เอกสาร 1.4.3, รูปที่ 48-52): ภาพรวมระบบ, อนุมัติสถานประกอบการ, พจนานุกรมทักษะ,
 * คำพ้องความหมาย, บันทึกข้อผิดพลาด และจัดการบัญชีผู้ใช้ (ระงับ/เปิดใช้งาน)
 */
@Controller
public class AdminController {

    private final AdminService adminService;
    private final DictionaryService dictionary;
    private final ErrorLogService errorLogs;
    private final FileStorageService fileStorage;
    private final CurrentUserService currentUserService;
    private final MatchService matchService;
    private final SkillReextractService reextract;
    private final StoredFileCleanupService fileCleanup;

    public AdminController(AdminService adminService, DictionaryService dictionary, ErrorLogService errorLogs,
                           FileStorageService fileStorage, CurrentUserService currentUserService, MatchService matchService,
                           SkillReextractService reextract, StoredFileCleanupService fileCleanup) {
        this.matchService = matchService;
        this.reextract = reextract;
        this.fileCleanup = fileCleanup;
        this.adminService = adminService;
        this.dictionary = dictionary;
        this.errorLogs = errorLogs;
        this.fileStorage = fileStorage;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/admin")
    public String overview(Model model) {
        model.addAttribute("o", adminService.overview());
        model.addAttribute("section", "overview");
        return "admin/overview";
    }

    /** ปุ่ม "คำนวณคะแนนใหม่ทั้งหมด" (หน้าภาพรวม): คำนวณทุกคู่ด้วยสูตร TF-IDF + Cosine ปัจจุบัน */
    @PostMapping("/admin/matches/recalculate")
    public String recalculateMatches(RedirectAttributes redirect) {
        try {
            int n = matchService.recalculateAll();
            redirect.addFlashAttribute("message", "คำนวณคะแนนใหม่แล้ว " + n + " คู่");
        } catch (NlpUnavailableException e) {
            redirect.addFlashAttribute("error", "เชื่อมต่อ NLP ไม่ได้ ยังไม่ได้เปลี่ยนคะแนน ลองใหม่อีกครั้ง");
        }
        return "redirect:/admin";
    }

    /** ปุ่ม "สกัดทักษะเรซูเม่ใหม่ทั้งหมด" (หน้าพจนานุกรม): ใช้หลังทีมเพิ่มคำใน skill_dictionary.csv ผ่าน git แล้วเปิดระบบใหม่ */
    @PostMapping("/admin/skills/reextract")
    public String reextractAll(RedirectAttributes redirect) {
        redirect.addFlashAttribute("message", reextractSummary());
        return "redirect:/admin/skills";
    }

    private String reextractSummary() {
        try {
            SkillReextractService.Result r = reextract.reextractAll();
            return "อ่านทักษะเรซูเม่ใหม่ " + r.resumes() + " ฉบับ (ทักษะเปลี่ยน " + r.changed() + " ฉบับ"
                    + (r.pairs() > 0 ? ", คำนวณคะแนนใหม่ " + r.pairs() + " คู่" : "") + ")";
        } catch (NlpUnavailableException e) {
            return "ยังไม่ได้อ่านทักษะเรซูเม่ใหม่ เพราะเชื่อมต่อระบบอ่านทักษะ (NLP) ไม่ได้ กดปุ่มอ่านทักษะเรซูเม่ใหม่ทั้งหมดในหน้าพจนานุกรมภายหลัง";
        }
    }

    /** ปุ่ม "ลบไฟล์ PDF ที่ค้าง" (หน้าภาพรวม): ปกติระบบลบเองทุกชั่วโมง ปุ่มนี้สั่งทันที (ไฟล์ที่ค้างเกิน 24 ชั่วโมง) */
    @PostMapping("/admin/files/cleanup")
    public String cleanupFiles(RedirectAttributes redirect) {
        int n = fileCleanup.deleteOrphans(StoredFileCleanupService.MIN_AGE);
        redirect.addFlashAttribute("message", n == 0 ? "ไม่มีไฟล์ PDF ที่ค้าง" : "ลบไฟล์ PDF ที่ค้างแล้ว " + n + " ไฟล์");
        return "redirect:/admin";
    }

    // ---------- อนุมัติสถานประกอบการ ----------

    @GetMapping("/admin/companies")
    public String companies(Model model) {
        model.addAttribute("requests", adminService.verificationRequests());
        model.addAttribute("section", "companies");
        return "admin/companies";
    }

    @PostMapping("/admin/companies/{userId}/review")
    public String review(@PathVariable Long userId, @RequestParam String decision, RedirectAttributes redirect) {
        boolean approve = "approve".equals(decision);
        try {
            adminService.review(userId, approve, currentUserService.getCurrentUser());
            redirect.addFlashAttribute("message", approve ? "อนุมัติสถานประกอบการแล้ว" : "ไม่อนุมัติคำขอแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/companies";
    }

    @GetMapping("/admin/companies/{userId}/document")
    public ResponseEntity<byte[]> document(@PathVariable Long userId) {
        return PdfResponses.inline(fileStorage.find(adminService.documentOf(userId)));
    }

    // ---------- พจนานุกรมทักษะ ----------

    @GetMapping("/admin/skills")
    public String skills(@RequestParam(required = false) String q, @RequestParam(required = false) Long edit, Model model) {
        model.addAttribute("skills", dictionary.search(q));
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("edit", edit);
        model.addAttribute("categories", DictionaryService.CATEGORIES);
        model.addAttribute("section", "skills");
        return "admin/skills";
    }

    @PostMapping("/admin/skills")
    public String addSkill(@RequestParam(required = false) String name, @RequestParam(required = false) String category,
                           RedirectAttributes redirect) {
        try {
            dictionary.addSkill(name, category);
            synced(redirect, "เพิ่มทักษะ " + name.trim() + " แล้ว");
        } catch (IllegalArgumentException | NullPointerException e) {
            redirect.addFlashAttribute("error", e instanceof NullPointerException ? "กรุณากรอกชื่อทักษะ" : e.getMessage());
        }
        return "redirect:/admin/skills";
    }

    @PostMapping("/admin/skills/{id}")
    public String updateSkill(@PathVariable Long id, @RequestParam(required = false) String name,
                              @RequestParam(required = false) String category, RedirectAttributes redirect) {
        try {
            dictionary.updateSkill(id, name, category);
            synced(redirect, "บันทึกการแก้ไขแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/skills?edit=" + id;
        }
        return "redirect:/admin/skills";
    }

    @PostMapping("/admin/skills/{id}/toggle")
    public String toggleSkill(@PathVariable Long id, RedirectAttributes redirect) {
        boolean active = dictionary.toggleSkill(id);
        synced(redirect, active ? "เปิดใช้งานทักษะแล้ว" : "ปิดใช้งานทักษะแล้ว");
        return "redirect:/admin/skills";
    }

    /** ลบทักษะถาวร (ถ้ายังมีประกาศที่เปิดรับใช้อยู่จะไม่ลบ และบอกให้ใช้ปิดใช้งาน) */
    @PostMapping("/admin/skills/{id}/delete")
    public String deleteSkill(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            dictionary.deleteSkill(id);
            synced(redirect, "ลบทักษะแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/skills";
    }

    // ---------- คำพ้องความหมาย ----------

    @GetMapping("/admin/synonyms")
    public String synonyms(@RequestParam(required = false) Long edit, Model model) {
        model.addAttribute("edit", edit);
        model.addAttribute("synonyms", dictionary.allSynonyms());
        model.addAttribute("skills", dictionary.activeSkills());
        model.addAttribute("section", "synonyms");
        return "admin/synonyms";
    }

    @PostMapping("/admin/synonyms")
    public String addSynonym(@RequestParam(required = false) String alias, @RequestParam(required = false) String target,
                             RedirectAttributes redirect) {
        try {
            dictionary.addSynonym(alias, target);
            synced(redirect, "เชื่อม \"" + alias.trim() + "\" กับ " + target + " แล้ว");
        } catch (IllegalArgumentException | NullPointerException e) {
            redirect.addFlashAttribute("error", e instanceof NullPointerException ? "กรุณากรอกคำศัพท์" : e.getMessage());
        }
        return "redirect:/admin/synonyms";
    }

    @PostMapping("/admin/synonyms/{id}")
    public String updateSynonym(@PathVariable Long id, @RequestParam(required = false) String alias,
                                @RequestParam(required = false) String target, RedirectAttributes redirect) {
        try {
            dictionary.updateSynonym(id, alias, target);
            synced(redirect, "บันทึกการแก้ไขคำพ้องแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/synonyms?edit=" + id;
        }
        return "redirect:/admin/synonyms";
    }

    @PostMapping("/admin/synonyms/{id}/delete")
    public String deleteSynonym(@PathVariable Long id, RedirectAttributes redirect) {
        dictionary.deleteSynonym(id);
        synced(redirect, "ลบคำพ้องความหมายแล้ว");
        return "redirect:/admin/synonyms";
    }

    // ---------- ระบบ ----------

    @GetMapping("/admin/logs")
    public String logs(Model model) {
        model.addAttribute("logs", errorLogs.latest());
        model.addAttribute("section", "logs");
        return "admin/logs";
    }

    @GetMapping("/admin/users")
    public String users(@RequestParam(required = false) Long edit, Model model) {
        model.addAttribute("edit", edit);
        model.addAttribute("me", currentUserService.getCurrentUser().getId());
        model.addAttribute("users", adminService.usersList());
        model.addAttribute("section", "users");
        return "admin/users";
    }

    /** เพิ่มบัญชีโดยผู้ดูแล: รหัสผ่านที่กรอกเก็บแบบ hash และไม่แสดงซ้ำหลังบันทึก */
    @PostMapping("/admin/users")
    public String createUser(@RequestParam(required = false) String name, @RequestParam(required = false) String email,
                             @RequestParam(required = false) String password, @RequestParam(required = false) String role,
                             RedirectAttributes redirect) {
        try {
            adminService.createUser(name, email, password, role);
            redirect.addFlashAttribute("message", "เพิ่มบัญชีแล้ว แจ้งรหัสผ่านเริ่มต้นให้เจ้าของบัญชีเอง ระบบจะไม่แสดงรหัสนี้อีก");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/admin/users/{id}")
    public String updateUser(@PathVariable Long id, @RequestParam(required = false) String name,
                             @RequestParam(required = false) String email, RedirectAttributes redirect) {
        try {
            adminService.updateUser(id, name, email);
            redirect.addFlashAttribute("message", "บันทึกข้อมูลผู้ใช้แล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/users?edit=" + id;
        }
        return "redirect:/admin/users";
    }

    /** หน้ายืนยันก่อนลบบัญชี (แสดงว่าจะลบอะไรบ้าง) */
    @GetMapping("/admin/users/{id}/delete")
    public String confirmDelete(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            var target = adminService.userById(id);
            model.addAttribute("target", target);
            model.addAttribute("applicationCount", adminService.applicationCountFor(target));
            model.addAttribute("isSelf", target.getId().equals(currentUserService.getCurrentUser().getId()));
            model.addAttribute("section", "users");
            return "admin/user-delete";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/users";
        }
    }

    @PostMapping("/admin/users/{id}/delete")
    public String deleteUser(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            adminService.deleteUser(id, currentUserService.getCurrentUser());
            redirect.addFlashAttribute("message", "ลบบัญชีและข้อมูลของบัญชีนั้นแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/admin/users/{id}/toggle")
    public String toggleUser(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            boolean enabled = adminService.toggleEnabled(id);
            redirect.addFlashAttribute("message", enabled ? "เปิดใช้งานบัญชีแล้ว" : "ระงับบัญชีแล้ว");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    /** หลังแก้พจนานุกรม ส่งชุดใหม่ให้ NLP แล้วบอกผู้ดูแลว่าซิงก์สำเร็จหรือไม่ */
    /**
     * หลังแก้พจนานุกรม: ส่งชุดใหม่ให้ NLP แล้วสกัดทักษะใหม่ให้เรซูเม่ทุกฉบับ + คำนวณคะแนนใหม่ (แผน 30 พ.ย.)
     * ทักษะในเรซูเม่เก่าจึงอัปเดตตามทันที ไม่ต้องรอนักศึกษากดบันทึกใหม่
     */
    private void synced(RedirectAttributes redirect, String message) {
        if (dictionary.pushToNlp()) {
            redirect.addFlashAttribute("message", message + " · ระบบ NLP ใช้ชุดใหม่แล้ว · " + reextractSummary());
        } else {
            redirect.addFlashAttribute("message", message);
            redirect.addFlashAttribute("error", "บันทึกในฐานข้อมูลแล้ว แต่ส่งให้ระบบ NLP ไม่สำเร็จ (NLP อาจปิดอยู่) จะซิงก์อีกครั้งเมื่อเปิดระบบใหม่");
        }
    }
}
