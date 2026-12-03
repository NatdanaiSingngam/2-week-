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

    /**
     * Shortlist (A04 UC-34, ตาราง 51): บริษัทเพิ่ม/นำออกเอง ไม่ขึ้นกับผลคัดกรองหรือสถานะใบสมัคร
     * มีค่าเริ่มต้นในฐานข้อมูล เพื่อให้ ddl-auto=update เพิ่มคอลัมน์ให้ตารางที่มีข้อมูลเดิมได้
     */
    @Column(name = "is_shortlisted", nullable = false, columnDefinition = "boolean default false not null")
    private boolean shortlisted = false;

    /** เวลาที่เพิ่มเข้า Shortlist ล่าสุด (นำออก = null) */
    @Column(name = "shortlisted_at")
    private LocalDateTime shortlistedAt;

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
    public boolean isShortlisted() { return shortlisted; }
    public LocalDateTime getShortlistedAt() { return shortlistedAt; }

    /** เพิ่ม/นำออกจาก Shortlist (เพิ่มซ้ำไม่เปลี่ยนเวลาเดิม) */
    public void setShortlisted(boolean value) {
        if (value && !shortlisted) shortlistedAt = LocalDateTime.now();
        if (!value) shortlistedAt = null;
        this.shortlisted = value;
    }
}
