/*
 * ==== Workmatch · Backend · เชื่อมต่อ NLP service (Python) ====
 * ไฟล์: backend/src/main/java/com/workmatch/nlp/MatchResult.java
 * หน้าที่: ผลคะแนนที่ NLP ตอบกลับจาก POST /match
 * ถูกเรียกโดย: MatchService, NlpClient
 */
package com.workmatch.nlp;

import java.util.List;

/** ผลจาก /match: {"score":50.0,"cosine":70.7,"matched":["Java"],"missing":["Git"],"formula_version":"tfidf-cosine-v1","idf":{"java":1.2}} */
public record MatchResult(double score, double cosine, List<String> matched, List<String> missing,
                          @com.fasterxml.jackson.annotation.JsonProperty("formula_version") String formulaVersion,
                          java.util.Map<String, Double> idf) {

    /** ผลที่ไม่มีเวอร์ชันสูตร/น้ำหนัก IDF (NLP รุ่นเก่า หรือเทสต์) */
    public MatchResult(double score, double cosine, List<String> matched, List<String> missing) {
        this(score, cosine, matched, missing, null, null);
    }
}
