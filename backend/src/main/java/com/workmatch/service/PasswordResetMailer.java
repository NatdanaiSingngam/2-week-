/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/PasswordResetMailer.java
 * หน้าที่: ช่องทางส่งลิงก์รีเซ็ตรหัสผ่าน (UC-02)
 * ตัวที่ใช้จริง: DemoPasswordResetMailer (profile demo/h2), SmtpPasswordResetMailer (profile อื่น)
 * ถูกเรียกโดย: PasswordResetService
 */
package com.workmatch.service;

public interface PasswordResetMailer {

    /** ส่งลิงก์รีเซ็ตไปยังอีเมล ห้ามโยน exception ออกไป (หน้าเว็บต้องตอบข้อความเดิมเสมอ) */
    void send(String email, String resetLink);

    /** true = โหมดสาธิต: แสดงลิงก์บนหน้ายืนยันได้ */
    default boolean showsLinkOnPage() { return false; }
}
