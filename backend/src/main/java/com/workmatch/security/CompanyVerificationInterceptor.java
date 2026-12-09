/*
 * ==== Workmatch · Backend · ความปลอดภัย / ล็อกอิน ====
 * ไฟล์: backend/src/main/java/com/workmatch/security/CompanyVerificationInterceptor.java
 * หน้าที่: บริษัทที่ยังไม่ผ่านการยืนยันตัวตน ใช้ได้แค่หน้าโปรไฟล์ (ลงทะเบียนที่ WebConfig)
 * เรียกใช้: CurrentUserService, CompanyAccessService
 */
package com.workmatch.security;

import com.workmatch.entity.User;
import com.workmatch.service.CompanyAccessService;
import com.workmatch.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Optional;

/**
 * ตรวจทุกคำขอ /company/** ยกเว้น /company/profile (ทั้งเปิดดูและส่งฟอร์ม)
 * สถานะอ่านจากฐานข้อมูลทุกครั้ง ผู้ดูแลอนุมัติหรือยกเลิกแล้วมีผลทันทีโดยไม่ต้องล็อกอินใหม่
 */
@Component
public class CompanyVerificationInterceptor implements HandlerInterceptor {

    private final CurrentUserService currentUserService;
    private final CompanyAccessService companyAccess;

    public CompanyVerificationInterceptor(CurrentUserService currentUserService, CompanyAccessService companyAccess) {
        this.currentUserService = currentUserService;
        this.companyAccess = companyAccess;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        Optional<User> user = currentUserService.findCurrentUser();
        if (user.isEmpty() || companyAccess.isApproved(user.get().getId())) return true;
        response.sendRedirect(request.getContextPath() + "/company/profile");
        return false;
    }
}
