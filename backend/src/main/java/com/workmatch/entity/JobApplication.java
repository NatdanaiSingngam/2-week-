/*
 * ==== Workmatch · Backend · ตารางฐานข้อมูล (Entity) ====
 * ไฟล์: backend/src/main/java/com/workmatch/entity/JobApplication.java
 * หน้าที่: ใบสมัครงานของนักศึกษา
 * ตารางในฐานข้อมูล: job_applications
 * ถูกเรียกโดย: ApplicationService, DemoDataLoader, JobApplicationRepository, JobPostingService
 */
package com.workmatch.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * ตาราง job_applications: นักศึกษาสมัครงาน (เอกสาร 1.4.1.2.5-6, 1.4.2.3) 1 คนสมัครตำแหน่งเดิมได้ครั้งเดียว
 * ลบผู้ใช้หรือประกาศงานแล้วใบสมัครถูกลบตาม
 */
@Entity
@Table(name = "job_applications",
       uniqueConstraints = @UniqueConstraint(name = "uk_applications_student_job", columnNames = {"student_id", "job_id"}))
public class JobApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Job job;

    @Column(name = "cover_letter", columnDefinition = "TEXT")
    private String coverLetter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ApplicationStatus status = ApplicationStatus.PENDING;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private LocalDateTime appliedAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // ---- คะแนน ณ วันที่สมัคร (โมดูล 7) ล็อกตอนกดสมัคร ไม่เปลี่ยนตามเรซูเม่/พจนานุกรม/คลังเอกสารที่เปลี่ยนทีหลัง ----
    // ทุกคอลัมน์เว้นว่างได้: ใบสมัครเก่าก่อนมีคอลัมน์นี้ = ยังไม่ล็อก (ไม่เติมย้อนหลัง)
    @Column(name = "locked_score", precision = 5, scale = 1)
    private java.math.BigDecimal lockedScore;

    @Column(name = "locked_matched_skills", columnDefinition = "TEXT")
    private String lockedMatchedSkills;

    @Column(name = "locked_missing_skills", columnDefinition = "TEXT")
    private String lockedMissingSkills;

    @Column(name = "locked_resume_skills", columnDefinition = "TEXT")
    private String lockedResumeSkills;

    @Column(name = "locked_job_skills", columnDefinition = "TEXT")
    private String lockedJobSkills;

    /** น้ำหนัก IDF ที่ใช้จริง (JSON {ทักษะตัวพิมพ์เล็ก: น้ำหนัก}) */
    @Column(name = "locked_idf", columnDefinition = "TEXT")
    private String lockedIdf;

    @Column(name = "score_formula_version", length = 40)
    private String scoreFormulaVersion;

    @Column(name = "score_dictionary_version", length = 40)
    private String scoreDictionaryVersion;

    @Column(name = "score_locked_at")
    private LocalDateTime scoreLockedAt;

    @PrePersist
    void onCreate() {
        appliedAt = LocalDateTime.now();
        updatedAt = appliedAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public User getStudent() { return student; }
    public void setStudent(User student) { this.student = student; }
    public Job getJob() { return job; }
    public void setJob(Job job) { this.job = job; }
    public String getCoverLetter() { return coverLetter; }
    public void setCoverLetter(String coverLetter) { this.coverLetter = coverLetter; }
    public ApplicationStatus getStatus() { return status; }
    public void setStatus(ApplicationStatus status) { this.status = status; }
    public LocalDateTime getAppliedAt() { return appliedAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public java.math.BigDecimal getLockedScore() { return lockedScore; }
    public String getLockedMatchedSkills() { return lockedMatchedSkills; }
    public String getLockedMissingSkills() { return lockedMissingSkills; }
    public String getLockedResumeSkills() { return lockedResumeSkills; }
    public String getLockedJobSkills() { return lockedJobSkills; }
    public String getLockedIdf() { return lockedIdf; }
    public String getScoreFormulaVersion() { return scoreFormulaVersion; }
    public String getScoreDictionaryVersion() { return scoreDictionaryVersion; }
    public LocalDateTime getScoreLockedAt() { return scoreLockedAt; }
    public boolean isScoreLocked() { return lockedScore != null; }

    /** ล็อกคะแนน ณ วันที่สมัคร (เรียกครั้งเดียวตอนสร้างใบสมัคร โดย ApplicationService.apply) */
    public void lockScore(com.workmatch.service.ScoreSnapshot s) {
        this.lockedScore = s.score();
        this.lockedMatchedSkills = s.matchedJson();
        this.lockedMissingSkills = s.missingJson();
        this.lockedResumeSkills = s.resumeSkillsJson();
        this.lockedJobSkills = s.jobSkillsJson();
        this.lockedIdf = s.idfJson();
        this.scoreFormulaVersion = s.formulaVersion();
        this.scoreDictionaryVersion = s.dictionaryVersion();
        this.scoreLockedAt = s.lockedAt();
    }
}
