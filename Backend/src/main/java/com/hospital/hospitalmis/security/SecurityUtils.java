package com.hospital.hospitalmis.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.hospital.hospitalmis.dto.exception.AppException;

@Component
public class SecurityUtils {
    public Long getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {
            return ((CustomUserDetails) authentication.getPrincipal()).getUserId();
        }
        throw new RuntimeException("Unauthorized: User not found in context");
    }
    public String getCurrentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {
            return ((CustomUserDetails) authentication.getPrincipal()).getUsername();
        }
        throw new RuntimeException("Unauthorized: User not found in context");
    }

    public Long getCurrentPatientId() {

        // 1. Lấy Authentication từ SecurityContextHolder
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 2. Kiểm tra authentication
        // 3. Kiểm tra principal có phải CustomUserDetails

        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {

            CustomUserDetails userDetails = (CustomUserDetails)authentication.getPrincipal();

            // 4. Lấy patientId
            Long patientId = userDetails.getPatientId();

            // 5. Kiểm tra patientId == null
            if (patientId == null) {
                throw new AppException(403, "Tài khoản không liên kết hồ sơ bệnh nhân!");
            }

            // 6. Trả về patientId
            return patientId;
        }

        // 7. Không xác định được người đăng nhập
        throw new AppException(401,"Chưa xác thực!");
    }
    public boolean hasRole(String role) {
    Authentication authentication =
            SecurityContextHolder.getContext().getAuthentication();

    if (authentication == null || !authentication.isAuthenticated()) {
        return false;
    }

    return authentication.getAuthorities()
            .stream()
            .anyMatch(authority ->
                    authority.getAuthority().equals("ROLE_" + role)
            );
}
}