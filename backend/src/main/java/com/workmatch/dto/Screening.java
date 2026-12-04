/*
 * ==== Workmatch · Backend · ข้อมูลที่ส่งให้หน้าเว็บ (DTO) ====
 * ไฟล์: backend/src/main/java/com/workmatch/dto/Screening.java
 * หน้าที่: ผลคัดกรองผู้สมัคร 1 คนกับเกณฑ์ของประกาศ 1 ประกาศ (A04 UC-33, 2.7)
 *          ผลรวม ผ่าน / ไม่ผ่าน / ข้อมูลไม่ครบ / ไม่มีเกณฑ์ พร้อมผลและเหตุผลรายเกณฑ์
 * สร้างโดย: ScreeningService
 * ใช้ใน: Views.ApplicantItem, Views.CandidateDetail -> company/candidate.html, company/job-detail.html, CSV ผู้สมัคร
 */
package com.workmatch.dto;

import java.util.List;

public final class Screening {

    private Screening() { }

    /** ผลของเกณฑ์ 1 ข้อ หรือผลรวมของผู้สมัคร */
    public enum Outcome {
        PASS("ผ่าน", "badge-pass"),
        FAIL("ไม่ผ่าน", "badge-fail"),
        INCOMPLETE("ข้อมูลไม่ครบ", "badge-incomplete"),
        NO_CRITERIA("ไม่มีเกณฑ์", "badge-none");

        private final String label;
        private final String cssClass;

        Outcome(String label, String cssClass) {
            this.label = label;
            this.cssClass = cssClass;
        }

        public String getLabel() { return label; }
        public String getCssClass() { return cssClass; }
    }

    /** ชื่อเกณฑ์ (ใช้เรียงลำดับและแสดงผล) */
    public enum Criterion {
        MIN_MATCH_SCORE("คะแนนความสอดคล้องขั้นต่ำ"),
        REQUIRED_SKILLS("ทักษะบังคับ"),
        MIN_GPA("GPA ขั้นต่ำ"),
        MAJOR("สาขาวิชาที่รับ"),
        COOP_PERIOD("ช่วงฝึกสหกิจ");

        private final String label;

        Criterion(String label) { this.label = label; }

        public String getLabel() { return label; }
    }

    /** ผลของเกณฑ์ 1 ข้อ เช่น (GPA ขั้นต่ำ, ไม่ผ่าน, "GPA 2.40 ต่ำกว่าเกณฑ์ 2.50") */
    public record CriterionResult(Criterion criterion, Outcome outcome, String reason) { }

    /**
     * ผลคัดกรองของผู้สมัคร: overall คิดจากทุกเกณฑ์ที่บริษัทตั้ง
     * มีข้อใด "ไม่ผ่าน" = ไม่ผ่าน, ไม่มีข้อไม่ผ่านแต่มีข้อ "ข้อมูลไม่ครบ" = ข้อมูลไม่ครบ, ผ่านทุกข้อ = ผ่าน,
     * บริษัทไม่ได้ตั้งเกณฑ์ข้อใดเลย = ไม่มีเกณฑ์
     */
    public record Result(Outcome overall, List<CriterionResult> items) {

        public static Result of(List<CriterionResult> items) {
            Outcome overall;
            if (items.isEmpty()) overall = Outcome.NO_CRITERIA;
            else if (items.stream().anyMatch(i -> i.outcome() == Outcome.FAIL)) overall = Outcome.FAIL;
            else if (items.stream().anyMatch(i -> i.outcome() == Outcome.INCOMPLETE)) overall = Outcome.INCOMPLETE;
            else overall = Outcome.PASS;
            return new Result(overall, List.copyOf(items));
        }

        public long passedCount() {
            return items.stream().filter(i -> i.outcome() == Outcome.PASS).count();
        }

        public long failedCount() {
            return items.stream().filter(i -> i.outcome() == Outcome.FAIL).count();
        }

        public long incompleteCount() {
            return items.stream().filter(i -> i.outcome() == Outcome.INCOMPLETE).count();
        }

        /** ป้ายสั้นข้างชื่อผู้สมัคร เช่น "ผ่านทุกเกณฑ์", "ไม่ผ่าน 1 ข้อ", "ข้อมูลไม่ครบ 2 ข้อ" */
        public String shortLabel() {
            return switch (overall) {
                case PASS -> "ผ่านทุกเกณฑ์";
                case FAIL -> "ไม่ผ่าน " + failedCount() + " ข้อ";
                case INCOMPLETE -> "ข้อมูลไม่ครบ " + incompleteCount() + " ข้อ";
                case NO_CRITERIA -> "ไม่มีเกณฑ์";
            };
        }

        /** เกณฑ์ที่ไม่ผ่านหรือข้อมูลไม่ครบ (แสดงเหตุผลสั้นในรายชื่อผู้สมัคร) */
        public List<CriterionResult> notPassed() {
            return items.stream().filter(i -> i.outcome() != Outcome.PASS).toList();
        }

        /** สรุปสั้นสำหรับตาราง/CSV เช่น "ไม่ผ่าน (ผ่าน 2 จาก 4 เกณฑ์)" */
        public String summary() {
            if (overall == Outcome.NO_CRITERIA) return overall.getLabel();
            return overall.getLabel() + " (ผ่าน " + passedCount() + " จาก " + items.size() + " เกณฑ์)";
        }
    }
}
