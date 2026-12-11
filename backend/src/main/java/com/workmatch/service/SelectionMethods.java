/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/SelectionMethods.java
 * หน้าที่: รายการรูปแบบการคัดเลือก (เลือกได้หลายข้อ + "อื่น ๆ" ระบุเอง) ในหน้าโปรไฟล์บริษัท
 *          บันทึกเป็นข้อความคั่นด้วย ", " ในคอลัมน์ selection_method เดิม (ไม่เปลี่ยนคอลัมน์/ไม่แก้ข้อมูลเดิม)
 * ถูกเรียกโดย: CompanyController
 */
package com.workmatch.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class SelectionMethods {

    public static final String OTHER = "อื่น ๆ";
    public static final String SEPARATOR = ", ";
    public static final int MAX_LENGTH = 200;

    /** แก้รายการที่นี่ที่เดียว */
    public static final List<String> ALL = List.of(
            "พิจารณาจากเรซูเม่/ผลงาน",
            "ข้อเขียน",
            "ทดสอบปฏิบัติ",
            "สัมภาษณ์");

    private SelectionMethods() {
    }

    public static List<String> options() {
        List<String> o = new ArrayList<>(ALL);
        o.add(OTHER);
        return o;
    }

    /** checked = ช่องที่ติ๊ก (รวม "อื่น ๆ" ถ้ามีข้อความ), other = ข้อความในช่อง "อื่น ๆ" */
    public record Form(Set<String> checked, String other) {}

    /** แยกค่าที่บันทึกไว้: ส่วนที่อยู่ในรายการ = ติ๊ก, ส่วนที่เหลือ (เช่นค่าเดิมพิมพ์เอง) = "อื่น ๆ" พร้อมข้อความเดิม */
    public static Form toForm(String stored) {
        Set<String> checked = new LinkedHashSet<>();
        List<String> rest = new ArrayList<>();
        if (stored != null && !stored.isBlank()) {
            for (String part : stored.split(",")) {
                String t = part.trim();
                if (t.isEmpty()) continue;
                if (ALL.contains(t)) checked.add(t); else rest.add(t);
            }
        }
        String other = String.join(SEPARATOR, rest);
        if (!other.isEmpty()) checked.add(OTHER);
        return new Form(checked, other);
    }

    /**
     * แปลงค่าจากฟอร์มเป็นค่าที่บันทึก ทุกข้อต้องอยู่ในรายการ; "อื่น ๆ" ต้องมีข้อความ
     * ถ้าผู้ใช้ไม่ได้แก้ (ได้ผลเท่ากับค่าเดิม) คืนค่าเดิมตามตัวอักษร เพื่อไม่ให้ค่าเดิมเปลี่ยนรูป
     */
    public static String resolve(List<String> choices, String other, String current) {
        Set<String> picked = new LinkedHashSet<>();
        if (choices != null) {
            for (String c : choices) {
                String t = c == null ? "" : c.trim();
                if (t.isEmpty()) continue;
                if (!ALL.contains(t) && !OTHER.equals(t)) {
                    throw new IllegalArgumentException("รูปแบบการคัดเลือกไม่อยู่ในรายการที่กำหนด กรุณาเลือกจากรายการ");
                }
                picked.add(t);
            }
        }
        String text = other == null ? "" : other.trim();
        if (picked.contains(OTHER) && text.isEmpty()) {
            throw new IllegalArgumentException("กรุณาระบุรูปแบบการคัดเลือกในช่อง \"อื่น ๆ\"");
        }
        if (!picked.contains(OTHER)) text = "";

        List<String> parts = new ArrayList<>();
        for (String m : ALL) if (picked.contains(m)) parts.add(m);
        if (!text.isEmpty()) parts.add(text);
        if (parts.isEmpty()) return null;

        if (current != null && !current.isBlank()) {
            Form before = toForm(current);
            Set<String> nowChecked = new LinkedHashSet<>(picked);
            if (text.isEmpty()) nowChecked.remove(OTHER);
            if (before.checked().equals(nowChecked) && normalize(before.other()).equals(normalize(text))) {
                return current;
            }
        }
        String joined = String.join(SEPARATOR, parts);
        if (joined.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("รูปแบบการคัดเลือกยาวเกิน " + MAX_LENGTH + " ตัวอักษร");
        }
        return joined;
    }

    private static String normalize(String s) {
        return String.join(SEPARATOR, Arrays.stream(s.split(",")).map(String::trim).filter(t -> !t.isEmpty()).toList());
    }
}
