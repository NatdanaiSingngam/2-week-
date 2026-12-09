/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/ScoreSnapshot.java
 * หน้าที่: ภาพคะแนน ณ วันที่สมัคร: คะแนน ทักษะที่ตรง/ขาด ทักษะสองฝั่ง น้ำหนัก IDF เวอร์ชันสูตร เวอร์ชันพจนานุกรม และเวลา
 * ถูกเรียกโดย: MatchService (สร้าง), ApplicationService (เก็บลง job_applications), JobApplication.lockScore
 */
package com.workmatch.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** ค่าทุกช่องเก็บตามที่ NLP ตอบและตามข้อมูล ณ ตอนนั้น (list เป็น JSON) */
public record ScoreSnapshot(BigDecimal score, String matchedJson, String missingJson, String resumeSkillsJson,
                            String jobSkillsJson, String idfJson, String formulaVersion, String dictionaryVersion,
                            LocalDateTime lockedAt) {
}
