package com.hospital.hospitalmis.service;

import org.springframework.stereotype.Service;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.Staff;
import com.hospital.hospitalmis.repository.StaffRepository;
import com.hospital.hospitalmis.security.SecurityUtils;

@Service
public class StaffAccessService {
    private final SecurityUtils securityUtils;

    private final StaffRepository staffRepository;

    public StaffAccessService(SecurityUtils securityUtils,
            StaffRepository staffRepository) {
        this.securityUtils = securityUtils;
        this.staffRepository = staffRepository;
    }

    public Staff getCurrentPharmacist() {

        // 1. Kiểm tra role PHARMACIST
        if(!securityUtils.hasRole("PHARMACIST")){
            throw new AppException(403,"Bạn không có quyền truy cập!");
        }
        // 2. Lấy userId từ SecurityUtils
        Long userId = securityUtils.getCurrentUserId();
        // 3. Tìm Staff theo userId
        Staff staff = staffRepository.findByUser_Id(userId)
            .orElseThrow(() -> new AppException(404, "Tài khoản chưa liên kết với hồ sơ dược sĩ. Vui lòng liên hệ quản trị viên."));
        // 4. Kiểm tra nhân viên chưa bị xóa mềm
        if (!Boolean.FALSE.equals(staff.getIsDeleted()) || !Boolean.TRUE.equals(staff.getIsActive())) {
            throw new AppException(403, "Nhân viên không còn hoạt động!");
        }
        // 5. Kiểm tra staffType tương ứng với dược sĩ
        if(!"PHARMACIST".equals(staff.getStaffType())){
            throw new AppException(403, "Bạn không phải dược sĩ!");
        }
        // 6. Trả về Staff
        return staff;
    }
}
