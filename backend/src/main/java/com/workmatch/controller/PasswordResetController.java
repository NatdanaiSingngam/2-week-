/*
 * ==== Workmatch · Backend · Controller (รับคำขอจากเบราว์เซอร์) ====
 * ไฟล์: backend/src/main/java/com/workmatch/controller/PasswordResetController.java
 * หน้าที่: ลืมรหัสผ่าน (UC-02): ขอลิงก์รีเซ็ตทางอีเมล และตั้งรหัสผ่านใหม่จากลิงก์
 * URL ที่รับ: GET/POST /forgot-password, GET/POST /reset-password?token=...
 * แสดงผลที่หน้า: frontend/templates/forgot-password.html, frontend/templates/reset-password.html
 * ลิงก์ในอีเมลสร้างจาก APP_BASE_URL (ค่าเริ่มต้น http://localhost:8080) ไม่ใช้ Host header ของคำขอ
 * เรียกใช้: PasswordResetService, EmailNormalizer
 */
package com.workmatch.controller;

import com.workmatch.service.EmailNormalizer;
import com.workmatch.service.PasswordResetService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PasswordResetController {

    /** ข้อความเดียวที่ตอบเสมอ ไม่ว่าอีเมลมีบัญชีหรือไม่ */
    public static final String SENT_MESSAGE = "ถ้ามีบัญชีนี้ ระบบจะส่งลิงก์รีเซ็ตให้";

    private final PasswordResetService service;
    private final String baseUrl;

    public PasswordResetController(PasswordResetService service,
                                   @Value("${APP_BASE_URL:http://localhost:8080}") String baseUrl) {
        this.service = service;
        String b = baseUrl == null || baseUrl.isBlank() ? "http://localhost:8080" : baseUrl.trim();
        this.baseUrl = b.replaceAll("/+$", "");
    }

    @GetMapping("/forgot-password")
    public String forgotForm() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotSubmit(@RequestParam(required = false) String email, Model model) {
        String cleaned = EmailNormalizer.clean(email);
        if (!EmailNormalizer.isValid(cleaned)) {
            // รูปแบบผิดไม่เกี่ยวกับว่ามีบัญชีหรือไม่ จึงแจ้งได้
            model.addAttribute("error", EmailNormalizer.INVALID_MESSAGE);
            model.addAttribute("email", cleaned);
            return "forgot-password";
        }
        PasswordResetService.RequestResult result = service.requestReset(cleaned, baseUrl + "/reset-password");
        model.addAttribute("sentMessage", SENT_MESSAGE);
        model.addAttribute("demoLink", result.demoLink());
        return "forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetForm(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("token", token);
        if (!service.isValid(token)) {
            model.addAttribute("invalid", PasswordResetService.INVALID_LINK);
        }
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String resetSubmit(@RequestParam(required = false) String token,
                              @RequestParam(required = false) String password,
                              @RequestParam(required = false) String confirmPassword,
                              Model model) {
        try {
            service.resetPassword(token, password, confirmPassword);
        } catch (IllegalArgumentException e) {
            model.addAttribute("token", token);
            if (PasswordResetService.INVALID_LINK.equals(e.getMessage())) {
                model.addAttribute("invalid", e.getMessage());
            } else {
                model.addAttribute("error", e.getMessage());
            }
            return "reset-password";
        }
        return "redirect:/login?reset";
    }
}
