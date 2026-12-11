/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/BusinessTypes.java
 * หน้าที่: รายการประเภทกิจการให้เลือกจาก dropdown ในหน้าโปรไฟล์บริษัท (+ "อื่น ๆ" ระบุเอง)
 *          ค่าที่บันทึกยังเป็นข้อความในคอลัมน์ business_type เดิม (ไม่เปลี่ยนคอลัมน์/ไม่แก้ข้อมูลเดิม)
 * ถูกเรียกโดย: CompanyController
 */
package com.workmatch.service;

import java.util.ArrayList;
import java.util.List;

public final class BusinessTypes {

    public static final String OTHER = "อื่น ๆ";

    /** แก้รายการที่นี่ที่เดียว */
    public static final List<String> ALL = List.of(
            "ซอฟต์แวร์/ไอที/ดิจิทัล",
            "การผลิต/อุตสาหกรรม",
            "การเงิน/ธนาคาร/ประกันภัย",
            "ค้าปลีก/ค้าส่ง",
            "การศึกษา/วิจัย",
            "สุขภาพ/การแพทย์",
            "ท่องเที่ยว/โรงแรม/อาหาร",
            "ก่อสร้าง/อสังหาริมทรัพย์",
            "ขนส่ง/โลจิสติกส์",
            "เกษตร/พลังงาน/สิ่งแวดล้อม",
            "สื่อ/โฆษณา/ออกแบบ",
            "ภาครัฐ/รัฐวิสาหกิจ");

    public static final int MAX_LENGTH = 150;

    private BusinessTypes() {
    }

    /** ตัวเลือกใน dropdown: รายการมาตรฐาน + "อื่น ๆ" */
    public static List<String> options() {
        List<String> o = new ArrayList<>(ALL);
        o.add(OTHER);
        return o;
    }

    /** ค่าที่แสดงบนฟอร์ม: choice = ค่าใน dropdown, other = ข้อความในช่อง "อื่น ๆ" */
    public record Form(String choice, String other) {}

    /** ค่าเดิมที่ไม่อยู่ในรายการแสดงเป็น "อื่น ๆ" พร้อมข้อความเดิม (ไม่หาย) */
    public static Form toForm(String stored) {
        String s = stored == null ? "" : stored.trim();
        if (s.isEmpty()) return new Form("", "");
        if (ALL.contains(s)) return new Form(s, "");
        return new Form(OTHER, s);
    }

    /**
     * แปลงค่าจากฟอร์มเป็นค่าที่บันทึก: ต้องเป็นค่าในรายการ หรือ "อื่น ๆ" ที่มีข้อความ; ว่าง = ไม่ระบุ (null)
     * ค่าอื่นที่ส่งมาตรง ๆ (แก้ฟอร์มเอง) ถูกปฏิเสธด้วย IllegalArgumentException ภาษาไทย
     */
    public static String resolve(String choice, String other) {
        String c = choice == null ? "" : choice.trim();
        if (c.isEmpty()) return null;
        if (ALL.contains(c)) return c;
        if (OTHER.equals(c)) {
            String text = other == null ? "" : other.trim();
            if (text.isEmpty()) throw new IllegalArgumentException("กรุณาระบุประเภทกิจการในช่อง \"อื่น ๆ\"");
            if (text.length() > MAX_LENGTH) throw new IllegalArgumentException("ประเภทกิจการยาวเกิน " + MAX_LENGTH + " ตัวอักษร");
            return text;
        }
        throw new IllegalArgumentException("ประเภทกิจการไม่อยู่ในรายการที่กำหนด กรุณาเลือกจากรายการ");
    }
}
