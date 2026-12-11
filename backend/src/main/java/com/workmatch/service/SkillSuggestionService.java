/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/SkillSuggestionService.java
 * หน้าที่: แสดง/ยืนยัน/ปฏิเสธข้อเสนอ soft skill ของนิสิต (การ์ด "ทักษะที่ระบบคิดว่าคุณอาจมี" ในหน้าเรซูเม่)
 *          ยืนยัน = เพิ่มทักษะผ่านเส้นทางเดียวกับการเพิ่มทักษะเอง (ResumeExtrasService.addSkill) แล้วผู้เรียกคำนวณคะแนนใหม่
 *          ปฏิเสธ = DISMISSED ไม่เสนอซ้ำสำหรับเรซูเม่นี้
 *          ตัวอย่าง (ปุ่ม "คำนวณทักษะ") = เรียก /infer แสดงผลอย่างเดียว ไม่เขียนฐานข้อมูล
 * สิทธิ์: นิสิตจัดการได้เฉพาะข้อเสนอของเรซูเม่ตัวเอง (ตรวจเจ้าของทุกครั้ง id ของคนอื่น = ไม่พบ)
 * ถูกเรียกโดย: ResumeController
 */
package com.workmatch.service;

import com.workmatch.entity.Resume;
import com.workmatch.entity.SkillSuggestion;
import com.workmatch.entity.SuggestionStatus;
import com.workmatch.entity.User;
import com.workmatch.repository.ResumeRepository;
import com.workmatch.repository.ResumeSkillRepository;
import com.workmatch.repository.SkillEntryRepository;
import com.workmatch.repository.SkillSuggestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SkillSuggestionService {

    static final String NOT_FOUND = "ไม่พบข้อเสนอนี้ หรือข้อเสนอถูกจัดการไปแล้ว";

    /** ข้อมูลที่หน้าเรซูเม่ใช้แสดง 1 ข้อเสนอ: evidence แยกเป็นส่วนก่อน/คำที่ไฮไลต์/ส่วนหลัง (ไม่ไฮไลต์ถ้าหาไม่เจอ) */
    public record SuggestionView(Long id, String skillName, String evidence) {
    }

    private final SkillSuggestionRepository suggestions;
    private final ResumeRepository resumes;
    private final ResumeSkillRepository resumeSkills;
    private final ResumeExtrasService resumeExtras;
    private final SkillEntryRepository dictionary;
    private final SkillSuggestionRefresher refresher;

    public SkillSuggestionService(SkillSuggestionRepository suggestions, ResumeRepository resumes,
                                  ResumeSkillRepository resumeSkills, ResumeExtrasService resumeExtras,
                                  SkillEntryRepository dictionary, SkillSuggestionRefresher refresher) {
        this.dictionary = dictionary;
        this.refresher = refresher;
        this.suggestions = suggestions;
        this.resumes = resumes;
        this.resumeSkills = resumeSkills;
        this.resumeExtras = resumeExtras;
    }

    @Transactional(readOnly = true)
    public List<SuggestionView> pending(User student) {
        return resumes.findByUserId(student.getId())
                .map(r -> suggestions.findByResumeIdAndStatusOrderByIdAsc(r.getId(), SuggestionStatus.PENDING).stream()
                        // ทักษะที่ถูกลบ/ปิดใช้งานหลังสร้างข้อเสนอ: ไม่แสดง (แถวยังอยู่ ถ้าเปิดใช้งานใหม่จะกลับมาแสดง)
                        .filter(s -> SkillSuggestionRefresher.isActiveSkill(dictionary, s.getSkillName()))
                        .map(s -> new SuggestionView(s.getId(), s.getSkillName(), s.getEvidenceSentence()))
                        .toList())
                .orElse(List.of());
    }

    /** ตัวอย่างข้อเสนอของข้อความที่ยังไม่บันทึก (อ่านอย่างเดียว) found = ชื่อทักษะที่ "คำนวณทักษะ" พบแล้ว */
    @Transactional(readOnly = true)
    public List<SkillSuggestionRefresher.PreviewSuggestion> preview(User student, String text, List<String> found) {
        if (text == null || text.isBlank()) return List.of();
        return refresher.preview(resumes.findByUserId(student.getId()).orElse(null), text, found);
    }

    /** ยืนยัน: เพิ่มทักษะเข้าเรซูเม่ (เส้นทางเดียวกับเพิ่มเอง) แล้วตั้ง CONFIRMED คืนรหัสเรซูเม่ให้ผู้เรียกคำนวณคะแนนใหม่ */
    @Transactional
    public Long confirm(User student, Long suggestionId) {
        SkillSuggestion s = ownPending(student, suggestionId);
        Long resumeId = s.getResume().getId();
        boolean alreadyHas = resumeSkills.findByResumeId(resumeId).stream()
                .anyMatch(x -> x.getSkillName().equalsIgnoreCase(s.getSkillName()));
        if (!alreadyHas) resumeExtras.addSkill(student, s.getSkillName());
        s.decide(SuggestionStatus.CONFIRMED);
        suggestions.save(s);
        return resumeId;
    }

    /** ปฏิเสธ: ตั้ง DISMISSED (ไม่แตะทักษะของเรซูเม่) คืนชื่อทักษะ */
    @Transactional
    public String dismiss(User student, Long suggestionId) {
        SkillSuggestion s = ownPending(student, suggestionId);
        s.decide(SuggestionStatus.DISMISSED);
        suggestions.save(s);
        return s.getSkillName();
    }

    private SkillSuggestion ownPending(User student, Long suggestionId) {
        Resume own = resumes.findByUserId(student.getId()).orElseThrow(() -> new IllegalArgumentException(NOT_FOUND));
        if (suggestionId == null) throw new IllegalArgumentException(NOT_FOUND);
        return suggestions.findById(suggestionId)
                .filter(s -> s.getResume().getId().equals(own.getId()))
                .filter(s -> s.getStatus() == SuggestionStatus.PENDING)
                .filter(s -> SkillSuggestionRefresher.isActiveSkill(dictionary, s.getSkillName()))
                .orElseThrow(() -> new IllegalArgumentException(NOT_FOUND));
    }
}
