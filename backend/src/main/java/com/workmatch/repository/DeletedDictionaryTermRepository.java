/*
 * ==== Workmatch · Backend · เข้าถึงฐานข้อมูล (Repository) ====
 * ไฟล์: backend/src/main/java/com/workmatch/repository/DeletedDictionaryTermRepository.java
 * หน้าที่: ค้นหา / บันทึก / ลบข้อมูลในตาราง deleted_dictionary_terms
 * อ่าน/เขียนตาราง: deleted_dictionary_terms (entity DeletedDictionaryTerm) ผ่าน Spring Data JPA
 * ถูกเรียกโดย: DictionaryService
 */
package com.workmatch.repository;

import com.workmatch.entity.DeletedDictionaryTerm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DeletedDictionaryTermRepository extends JpaRepository<DeletedDictionaryTerm, Long> {
    boolean existsByTerm(String term);
    Optional<DeletedDictionaryTerm> findByTerm(String term);
}
