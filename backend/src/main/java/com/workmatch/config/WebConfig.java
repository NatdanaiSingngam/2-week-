/*
 * ==== Workmatch · Backend · ตั้งค่าระบบ ====
 * ไฟล์: backend/src/main/java/com/workmatch/config/WebConfig.java
 * หน้าที่: ลงทะเบียนตัวตรวจคำขอ (interceptor) ของ Spring MVC
 * เรียกใช้: CompanyVerificationInterceptor
 */
package com.workmatch.config;

import com.workmatch.security.CompanyVerificationInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final CompanyVerificationInterceptor companyVerification;

    public WebConfig(CompanyVerificationInterceptor companyVerification) {
        this.companyVerification = companyVerification;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(companyVerification)
                .addPathPatterns("/company/**")
                .excludePathPatterns("/company/profile", "/company/profile/**");
    }
}
