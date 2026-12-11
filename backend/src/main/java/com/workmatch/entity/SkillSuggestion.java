/*
 * ==== Workmatch · Backend · ตารางฐานข้อมูล (Entity) ====
 * ไฟล์: backend/src/main/java/com/workmatch/entity/SkillSuggestion.java
 * หน้าที่: ข้อเสนอ soft skill ที่ระบบอนุมานจากเรซูเม่ (NLP POST /infer) รอให้นิสิตยืนยันหรือปฏิเสธ
 *          ข้อเสนอไม่นับในคะแนนจับคู่จนกว่านิสิตจะยืนยัน (ยืนยันแล้วทักษะเข้าตาราง resume_skills)
 * ตารางในฐานข้อมูล: skill_suggestions
 * ถูกเรียกโดย: SkillSuggestionRepository, SkillSuggestionRefresher, SkillSuggestionService
 */
package com.workmatch.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

@Entity
@Table(name = "skill_suggestions", indexes = @Index(name = "idx_skill_suggestions_resume", columnList = "resume_id"))
public class SkillSuggestion {

    public static final int EVIDENCE_MAX = 120;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ลบเรซูเม่แล้วข้อเสนอถูกลบด้วย (service ลบเองก่อน และมี ON DELETE CASCADE กันพลาด) */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resume_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Resume resume;

    @Column(name = "skill_name", nullable = false, length = 100)
    private String skillName;

    /** รหัสกฎที่ใช้อนุมาน เช่น L1, T2 (soft_skill_rules.csv) */
    @Column(name = "rule_id", length = 20)
    private String ruleId;

    /** ประโยคหลักฐานจากเรซูเม่ ไม่เกิน 120 ตัวอักษร */
    @Column(name = "evidence_sentence", length = EVIDENCE_MAX)
    private String evidenceSentence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SuggestionStatus status = SuggestionStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    public SkillSuggestion() {}

    public SkillSuggestion(Resume resume, String skillName, String ruleId, String evidenceSentence) {
        this.resume = resume;
        this.skillName = skillName;
        this.ruleId = ruleId;
        this.evidenceSentence = trimEvidence(evidenceSentence);
    }

    /** ตัดประโยคหลักฐานให้ไม่เกิน 120 ตัวอักษร (ตัดยาวเกินแล้วลงท้ายด้วย …) */
    public static String trimEvidence(String s) {
        if (s == null) return null;
        String t = s.strip().replaceAll("\\s+", " ");
        return t.length() <= EVIDENCE_MAX ? t : t.substring(0, EVIDENCE_MAX - 1) + "…";
    }

    public void decide(SuggestionStatus decision) {
        this.status = decision;
        this.decidedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Resume getResume() { return resume; }
    public String getSkillName() { return skillName; }
    public String getRuleId() { return ruleId; }
    public String getEvidenceSentence() { return evidenceSentence; }
    public SuggestionStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
}
