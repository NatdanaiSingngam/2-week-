/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/SkillSuggestionRefresher.java
 * หน้าที่: สร้างข้อเสนอ soft skill (สถานะ PENDING) ใหม่ทุกครั้งที่บันทึกหรือสกัดทักษะเรซูเม่ซ้ำ
 *          เรียก NLP POST /infer กับข้อความเรซูเม่ (ประมวลผลในเครื่องที่ NLP service ของระบบเท่านั้น ไม่ log ข้อความ)
 * กติกา: ตัดทักษะที่เรซูเม่มีแล้ว (สกัดตรงได้หรือเพิ่มเอง), ทักษะที่เคย CONFIRMED/DISMISSED สำหรับเรซูเม่นี้
 *        และทักษะที่ไม่อยู่ในพจนานุกรมที่เปิดใช้งาน (ถูกลบ/ปิดใช้งาน) เพื่อไม่ให้ปุ่มยืนยัน error
 *        ข้อเสนอ PENDING เดิมถูกแทนด้วยชุดใหม่ ไม่แตะ CONFIRMED/DISMISSED และไม่ยืนยันอะไรเอง
 * ถูกเรียกโดย: ResumeService.saveResume, SkillReextractService
 */
package com.workmatch.service;

import com.workmatch.entity.Resume;
import com.workmatch.entity.ResumeSkill;
import com.workmatch.entity.SkillSuggestion;
import com.workmatch.entity.SuggestionStatus;
import com.workmatch.nlp.InferredSkill;
import com.workmatch.nlp.NlpClient;
import com.workmatch.entity.SkillEntry;
import com.workmatch.repository.ResumeSkillRepository;
import com.workmatch.repository.SkillEntryRepository;
import com.workmatch.repository.SkillSuggestionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class SkillSuggestionRefresher {

    private static final Logger log = LoggerFactory.getLogger(SkillSuggestionRefresher.class);

    private final NlpClient nlpClient;
    private final SkillSuggestionRepository suggestions;
    private final ResumeSkillRepository resumeSkills;
    private final SkillEntryRepository dictionary;

    public SkillSuggestionRefresher(NlpClient nlpClient, SkillSuggestionRepository suggestions, ResumeSkillRepository resumeSkills,
                                    SkillEntryRepository dictionary) {
        this.nlpClient = nlpClient;
        this.suggestions = suggestions;
        this.resumeSkills = resumeSkills;
        this.dictionary = dictionary;
    }

    /** ทักษะนี้อยู่ในพจนานุกรมและเปิดใช้งานอยู่ (ชื่อมาตรฐาน ไม่สนตัวพิมพ์) */
    static boolean isActiveSkill(SkillEntryRepository dictionary, String name) {
        return name != null && dictionary.findByNameIgnoreCase(name.trim()).map(SkillEntry::isActive).orElse(false);
    }

    /**
     * แทนข้อเสนอ PENDING ของเรซูเม่นี้ด้วยผล /infer ชุดใหม่ คืนจำนวนข้อเสนอ PENDING ที่บันทึก
     * NLP ล่มหรือปิด NLP_INFER: NlpClient คืนรายการว่าง (ข้อเสนอ PENDING เดิมถูกล้าง) การบันทึกเรซูเม่ไม่ล้ม
     * ถ้าเกิดข้อผิดพลาดอื่นระหว่างเรียก NLP จะข้ามรอบนี้และคงข้อเสนอเดิมไว้
     */
    @Transactional
    public int refresh(Resume resume) {
        List<InferredSkill> proposals;
        try {
            proposals = nlpClient.infer(resume.getRawText());
        } catch (RuntimeException e) {
            log.warn("สร้างข้อเสนอ soft skill ไม่สำเร็จ (resume {}): {}", resume.getId(), e.getClass().getSimpleName());
            return 0;
        }
        Set<String> skip = new HashSet<>();
        for (ResumeSkill s : resumeSkills.findByResumeId(resume.getId())) skip.add(key(s.getSkillName()));
        for (SkillSuggestion s : suggestions.findByResumeId(resume.getId())) {
            if (s.getStatus() != SuggestionStatus.PENDING) skip.add(key(s.getSkillName()));
        }
        suggestions.deleteByResumeIdAndStatus(resume.getId(), SuggestionStatus.PENDING);
        List<SkillSuggestion> rows = new ArrayList<>();
        for (InferredSkill p : proposals) {
            String name = p.name().trim();
            if (!isActiveSkill(dictionary, name)) continue; // ไม่อยู่ในพจนานุกรมที่ใช้งานอยู่
            if (!skip.add(key(name))) continue; // มีแล้ว / เคยตัดสินแล้ว / ซ้ำในผลเดียวกัน
            rows.add(new SkillSuggestion(resume, name, p.ruleId(), p.evidence()));
        }
        suggestions.saveAll(rows);
        return rows.size();
    }

    static String key(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }
}
