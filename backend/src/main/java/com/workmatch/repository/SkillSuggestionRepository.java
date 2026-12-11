/*
 * ==== Workmatch · Backend · เข้าถึงฐานข้อมูล (Repository) ====
 * ไฟล์: backend/src/main/java/com/workmatch/repository/SkillSuggestionRepository.java
 * หน้าที่: ค้นหา / บันทึก / ลบข้อมูลในตาราง skill_suggestions
 * ถูกเรียกโดย: SkillSuggestionRefresher, SkillSuggestionService, ResumeExtrasService, AdminService
 */
package com.workmatch.repository;

import com.workmatch.entity.SkillSuggestion;
import com.workmatch.entity.SuggestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface SkillSuggestionRepository extends JpaRepository<SkillSuggestion, Long> {
    List<SkillSuggestion> findByResumeId(Long resumeId);

    List<SkillSuggestion> findByResumeIdAndStatusOrderByIdAsc(Long resumeId, SuggestionStatus status);

    @Transactional
    @Modifying
    @Query("delete from SkillSuggestion s where s.resume.id = :resumeId and s.status = :status")
    void deleteByResumeIdAndStatus(@Param("resumeId") Long resumeId, @Param("status") SuggestionStatus status);

    @Transactional
    @Modifying
    @Query("delete from SkillSuggestion s where s.resume.id = :resumeId")
    void deleteByResumeId(@Param("resumeId") Long resumeId);
}
