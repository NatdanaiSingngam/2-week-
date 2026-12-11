/*
 * ==== Workmatch · Backend · เข้าถึงฐานข้อมูล (Repository) ====
 * ไฟล์: backend/src/main/java/com/workmatch/repository/PasswordResetTokenRepository.java
 * หน้าที่: ค้นหา / นับ / ยกเลิกโทเค็นรีเซ็ตรหัสผ่าน
 * อ่าน/เขียนตาราง: password_reset_tokens (entity PasswordResetToken)
 * ถูกเรียกโดย: PasswordResetService
 */
package com.workmatch.repository;

import com.workmatch.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** ใช้จำกัดจำนวนคำขอต่อชั่วโมง (นับทุกแถว รวมที่ถูกยกเลิกแล้ว) */
    long countByUser_IdAndCreatedAtAfter(Long userId, LocalDateTime since);

    List<PasswordResetToken> findByUser_IdOrderByCreatedAtAsc(Long userId);

    /** ยกเลิกโทเค็นที่ยังไม่ถูกใช้ทั้งหมดของผู้ใช้ */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PasswordResetToken t set t.usedAt = :now where t.user.id = :userId and t.usedAt is null")
    int invalidateAllForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    /** ใช้โทเค็นแบบครั้งเดียว: คืน 1 ถ้าสำเร็จ, 0 ถ้าถูกใช้/ยกเลิกไปก่อนแล้ว (กันส่งฟอร์มซ้ำพร้อมกัน) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PasswordResetToken t set t.usedAt = :now where t.id = :id and t.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") LocalDateTime now);
}
