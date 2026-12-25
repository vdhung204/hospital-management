package com.hospital.hospitalmis.service;

import org.springframework.stereotype.Service;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.Encounter;
import com.hospital.hospitalmis.entity.Staff;
import com.hospital.hospitalmis.repository.EncounterRepository;
import com.hospital.hospitalmis.repository.StaffRepository;
import com.hospital.hospitalmis.security.SecurityUtils;

@Service
public class EncounterAccessService {

    private final SecurityUtils securityUtils;
    private final StaffRepository staffRepository;
    private final EncounterRepository encounterRepository;

    public EncounterAccessService(
            SecurityUtils securityUtils,
            StaffRepository staffRepository,
            EncounterRepository encounterRepository) {
        this.staffRepository = staffRepository;
        this.securityUtils = securityUtils;
        this.encounterRepository = encounterRepository;
    }

    public Long getCurrentDoctorId() {
        if (!securityUtils.hasRole("DOCTOR")) {
            throw new AppException(403, "Bạn không được truy cập chức năng này!");
        }
        Long currentUserId = securityUtils.getCurrentUserId();
        Staff staff = staffRepository.findByUser_Id(currentUserId)
                .orElseThrow(() -> new AppException(403, "Không tìm thấy thông tin nhân viên!"));
        if (!Boolean.FALSE.equals(staff.getIsDeleted())) {
            throw new AppException(403, "  Nhân viên không còn hoạt động!");
        }
        if (!"DOCTOR".equals(staff.getStaffType())) {
            throw new AppException(
                    403,
                    "Nhân viên không phải bác sĩ");
        }
        return staff.getId();
    }

    public Encounter getAssignedEncounter(Long encounterId) {

        Long doctorId = getCurrentDoctorId();

        return encounterRepository
                .findByIdAndDoctorIdAndIsDeletedFalse(encounterId, doctorId)
                .orElseThrow(() -> new AppException(
                        404,
                        "Không tìm thấy lượt khám"));
    }

    public Encounter getEditableEncounter(Long encounterId) {

        Encounter encounter = getAssignedEncounter(encounterId);

        if (!"IN_PROGRESS".equals(encounter.getStatus())) {

            throw new AppException(
                    409,
                    "Chỉ được chỉnh sửa lượt khám đang diễn ra");
        }

        return encounter;
    }

    public Encounter getPatientEncounter(Long encounterId){
        if(!securityUtils.hasRole("PATIENT")){
            throw new AppException(403, "Bạn không có quyền truy cập!");
        }

        Long patientId = securityUtils.getCurrentPatientId();
        return encounterRepository.findByIdAndPatient_IdAndIsDeletedFalse(encounterId, patientId)
        .orElseThrow(() -> new AppException(404, "Không tìm thấy lượt khám!"));
    }
}
