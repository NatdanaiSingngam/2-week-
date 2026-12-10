/*
 * ==== Workmatch · Backend · ตารางฐานข้อมูล (Entity) ====
 * ไฟล์: backend/src/main/java/com/workmatch/entity/DeletedDictionaryTerm.java
 * หน้าที่: จดคำที่ผู้ดูแลลบออกจากพจนานุกรม (tombstone) กันไม่ให้ตอนเปิดระบบเติมกลับมาจาก skill_dictionary.csv
 * ตารางในฐานข้อมูล: deleted_dictionary_terms
 * ถูกเรียกโดย: DictionaryService, DeletedDictionaryTermRepository
 */
package com.workmatch.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * ตาราง deleted_dictionary_terms: ชื่อทักษะหรือคำพ้องที่ถูกลบ (เก็บเป็นตัวพิมพ์เล็ก)
 * DictionaryService.importFromNlp() ข้ามคำในตารางนี้ ถ้าผู้ดูแลเพิ่มคำนั้นกลับเองจะลบรายการออกจากตารางนี้
 */
@Entity
@Table(name = "deleted_dictionary_terms")
public class DeletedDictionaryTerm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String term;

    /** SKILL หรือ SYNONYM */
    @Column(nullable = false, length = 10)
    private String kind;

    @Column(name = "deleted_at", nullable = false)
    private LocalDateTime deletedAt;

    protected DeletedDictionaryTerm() {
    }

    public DeletedDictionaryTerm(String term, String kind) {
        this.term = term;
        this.kind = kind;
        this.deletedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getTerm() { return term; }
    public String getKind() { return kind; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
}
