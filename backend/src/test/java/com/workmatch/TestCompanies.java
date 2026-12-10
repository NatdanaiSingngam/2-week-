package com.workmatch;

import com.workmatch.entity.CompanyProfile;
import com.workmatch.entity.User;
import com.workmatch.entity.VerificationStatus;
import com.workmatch.repository.CompanyProfileRepository;

/** ตัวช่วยเตรียมข้อมูลเทสต์: ตั้งสถานะยืนยันตัวตนของบริษัท (บริษัทต้องผ่านแล้วจึงใช้หน้าบริษัทได้) */
final class TestCompanies {

    private TestCompanies() {
    }

    static User approve(CompanyProfileRepository profiles, User company) {
        return status(profiles, company, VerificationStatus.APPROVED);
    }

    static User status(CompanyProfileRepository profiles, User company, VerificationStatus status) {
        CompanyProfile p = profiles.findByUserId(company.getId()).orElseGet(() -> {
            CompanyProfile n = new CompanyProfile();
            n.setUser(company);
            return n;
        });
        p.setVerificationStatus(status);
        profiles.save(p);
        return company;
    }
}
