/*
 * ==== Workmatch · Backend · เชื่อมต่อ NLP service (Python) ====
 * ไฟล์: backend/src/main/java/com/workmatch/nlp/InferredSkill.java
 * หน้าที่: ข้อเสนอ soft skill 1 รายการที่ POST /infer ส่งกลับ (ยังไม่ใช่ทักษะของเรซูเม่ ต้องให้นิสิตยืนยันก่อน)
 */
package com.workmatch.nlp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InferredSkill(String name, String category, @JsonProperty("rule_id") String ruleId, String evidence) {
}
