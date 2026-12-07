/*
 * ==== Workmatch · Backend · Service (ตรรกะหลักของระบบ) ====
 * ไฟล์: backend/src/main/java/com/workmatch/service/CompanyAccessService.java
 * หน้าที่: ตอบว่าสถานประกอบการผ่านการยืนยันตัวตนหรือยัง (เกณฑ์เดียวที่ใช้ทั้งฝั่งบริษัทและฝั่งนักศึกษา)
 * เรียกใช้: CompanyProfileRepository
 * ถูกเรียกโดย: CompanyVerificationInterceptor, MatchService, ApplicationService, BookmarkService
 */
package com.workmatch.service;

import com.workmatch.entity.CompanyProfile;
import com.workmatch.repository.CompanyProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * เอกสาร 1.8.2: สถานประกอบการต้องผ่านการยืนยันตัวตนก่อนใช้งานระบบ
 * "ผ่าน" = verification_status เป็น APPROVED เท่านั้น (ยังไม่ส่ง / รออนุมัติ / ไม่อนุมัติ = ยังไม่ผ่าน)
 */
@Service
public class CompanyAccessService {

    private final CompanyProfileRepository companyProfiles;

    public CompanyAccessService(CompanyProfileRepository companyProfiles) {
        this.companyProfiles = companyProfiles;
    }

    @Transactional(readOnly = true)
    public boolean isApproved(Long companyUserId) {
        return companyProfiles.findByUserId(companyUserId).map(CompanyProfile::isVerified).orElse(false);
    }

    /** รหัสผู้ใช้ของบริษัทที่ผ่านแล้วทั้งหมด ใช้กรองรายการประกาศฝั่งนักศึกษา */
    @Transactional(readOnly = true)
    public Set<Long> approvedCompanyIds() {
        return companyProfiles.findApprovedUserIds();
    }
}
