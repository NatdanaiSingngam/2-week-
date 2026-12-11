/*
 * ==== Workmatch · Backend · ตารางฐานข้อมูล (Entity) ====
 * ไฟล์: backend/src/main/java/com/workmatch/entity/SuggestionStatus.java
 * หน้าที่: สถานะของข้อเสนอ soft skill (skill_suggestions.status)
 */
package com.workmatch.entity;

public enum SuggestionStatus {
    /** รอให้นิสิตตัดสินใจ ยังไม่นับในคะแนน */
    PENDING,
    /** นิสิตยืนยันแล้ว ทักษะถูกเพิ่มเข้า resume_skills */
    CONFIRMED,
    /** นิสิตกด "ไม่ใช่" จะไม่ถูกเสนอซ้ำสำหรับเรซูเม่นี้ */
    DISMISSED
}
