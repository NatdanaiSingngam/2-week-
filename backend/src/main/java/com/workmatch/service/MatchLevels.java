/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/MatchLevels.java
 * หน้าที่: เกณฑ์ป้ายระดับของค่าร้อยละความสอดคล้อง (ที่เดียวที่ต้องแก้ ถ้าจะปรับเกณฑ์)
 *     0–40 = ไม่เหมาะ, มากกว่า 40 ถึงต่ำกว่า 70 = ปานกลาง, 70–100 = เหมาะ
 *     (ข้อเสนอของทีมตามแนว A4 ยังไม่ยืนยันกับอาจารย์ ห้ามปรับให้พอดีกับข้อมูลจำลอง)
 * ถูกเรียกโดย: ThaiFormat (${@fmt.level(score)}, ${@fmt.levelLabel(lv)} ในทุกหน้าที่แสดงคะแนน), MatchService (ขั้นต่ำที่นับว่าจับคู่ได้)
 */
package com.workmatch.service;

public final class MatchLevels {

    /** ตั้งแต่ค่านี้ขึ้นไป = "เหมาะ" */
    public static final double SUITABLE_MIN = 70.0;
    /** ไม่เกินค่านี้ = "ไม่เหมาะ" มากกว่านี้ (แต่ต่ำกว่า SUITABLE_MIN) = "ปานกลาง" */
    public static final double UNSUITABLE_MAX = 40.0;

    private MatchLevels() {
    }

    /** ข้อความเกณฑ์สำหรับหน้าเว็บ (อ่านจากค่าด้านบนที่เดียว) เช่น "เหมาะ 70–100%" */
    public static String suitableText() {
        return "เหมาะ " + fmt(SUITABLE_MIN) + "–100%";
    }

    public static String mediumText() {
        return "ปานกลาง มากกว่า " + fmt(UNSUITABLE_MAX) + " ถึงต่ำกว่า " + fmt(SUITABLE_MIN) + "%";
    }

    public static String unsuitableText() {
        return "ไม่เหมาะ 0–" + fmt(UNSUITABLE_MAX) + "%";
    }

    private static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** คืนคีย์ระดับที่ใช้เป็น class CSS: high / medium / low (ไม่มีคะแนน = low) */
    public static String level(Number score) {
        if (score == null) return "low";
        double s = score.doubleValue();
        if (s >= SUITABLE_MIN) return "high";
        if (s > UNSUITABLE_MAX) return "medium";
        return "low";
    }

    /** ชื่อไทยของระดับ */
    public static String label(String level) {
        if ("high".equals(level)) return "เหมาะ";
        if ("medium".equals(level)) return "ปานกลาง";
        return "ไม่เหมาะ";
    }
}
