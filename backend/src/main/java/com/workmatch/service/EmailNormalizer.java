/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/EmailNormalizer.java
 * หน้าที่: ล้างอักขระที่มองไม่เห็นในอีเมลที่ผู้ใช้กรอก/วาง (ความกว้างศูนย์, ควบคุมทิศทาง, BOM, NBSP) แล้ว trim
 *          ไม่เปลี่ยนตัวพิมพ์ (ผู้เรียกแปลงเป็นตัวพิมพ์เล็กเองตามเดิม) ไม่แก้ข้อมูลที่อยู่ในฐานข้อมูลแล้ว
 * ถูกเรียกโดย: RegistrationService, CustomUserDetailsService, PasswordResetController, PasswordResetService
 */
package com.workmatch.service;

import java.util.regex.Pattern;

public final class EmailNormalizer {

    /** รูปแบบอีเมลเดียวกับ AdminService / RegistrationService */
    public static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    public static final int MAX_LENGTH = 255;
    public static final String INVALID_MESSAGE = "รูปแบบอีเมลไม่ถูกต้อง";

    // U+200B–U+200D (zero width space/non-joiner/joiner), U+2060 (word joiner), U+FEFF (BOM), U+200E/U+200F (LRM/RLM)
    private static final Pattern INVISIBLE = Pattern.compile("[\\u200B-\\u200F\\u2060\\uFEFF]");

    private EmailNormalizer() {}

    /** null = "" ; ลบอักขระซ่อน, NBSP เป็นช่องว่าง, แล้ว trim */
    public static String clean(String raw) {
        if (raw == null) return "";
        String s = INVISIBLE.matcher(raw).replaceAll("");
        s = s.replace('\u00A0', ' ');
        return s.trim();
    }

    /** ตรวจรูปแบบหลังล้างแล้ว */
    public static boolean isValid(String cleaned) {
        return cleaned != null && cleaned.length() <= MAX_LENGTH && EMAIL.matcher(cleaned).matches();
    }
}
