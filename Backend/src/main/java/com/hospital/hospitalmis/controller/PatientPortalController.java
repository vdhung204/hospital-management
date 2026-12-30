package com.hospital.hospitalmis.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import com.hospital.hospitalmis.dto.EncounterResponse;
import com.hospital.hospitalmis.dto.account.ChangePasswordRequest;
import com.hospital.hospitalmis.dto.account.PatientProfileUpdateRequest;
import com.hospital.hospitalmis.dto.appointment.AppointmentDetailDto;
import com.hospital.hospitalmis.dto.appointment.AppointmentRequest;
import com.hospital.hospitalmis.dto.auth.CurrentUserResponse;
import com.hospital.hospitalmis.dto.encounter.EncounterDetailResponse;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.AppointmentService;
import com.hospital.hospitalmis.service.EncounterDetailService;
import com.hospital.hospitalmis.service.EncounterService;
import com.hospital.hospitalmis.service.impl.PatientPortalServiceImpl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/portal")
@PreAuthorize("hasRole('PATIENT')")
public class PatientPortalController {

    private final SecurityUtils securityUtils;
    private final AppointmentService appointmentService;
    private final EncounterService encounterService;
    private final EncounterDetailService encounterDetailService;
    private final PatientPortalServiceImpl portalService;

    public PatientPortalController(SecurityUtils securityUtils,
                                   AppointmentService appointmentService,
                                   EncounterService encounterService,
                                   EncounterDetailService encounterDetailService,
                                   PatientPortalServiceImpl portalService) {
        this.securityUtils = securityUtils;
        this.appointmentService = appointmentService;
        this.encounterService = encounterService;
        this.encounterDetailService = encounterDetailService;
        this.portalService = portalService;
    }

    // --- HELPER: Lấy Patient ID từ Token ---
    @GetMapping("/encounters")
    public ResponseEntity<List<EncounterResponse>> getMyEncounters() {
        Long patientId = securityUtils.getCurrentPatientId();
        return ResponseEntity.ok(encounterService.getHistoryByPatient(patientId));
    }

    @GetMapping("/appointments")
    public ResponseEntity<List<AppointmentDetailDto>> getMyAppointments(
            @RequestParam(defaultValue = "upcoming") String view // "upcoming" hoặc "all"
    ) {
        Long patientId = securityUtils.getCurrentPatientId();

        if ("all".equals(view)) {
            return ResponseEntity.ok(appointmentService.getAllByPatient(patientId));
        } else {
            return ResponseEntity.ok(appointmentService.getUpcomingByPatient(patientId));
        }
    }

    // 3. Đặt lịch hẹn mới (Dành cho BN tự đặt)
    @PostMapping("/appointments")
    public ResponseEntity<AppointmentDetailDto> bookAppointment(@RequestBody AppointmentRequest req) {
        Long patientId = securityUtils.getCurrentPatientId();
        return ResponseEntity.ok(appointmentService.createForPatientByDoctor(
                patientId, req.getDoctorId(), req.getDepartmentId(), req.getScheduledAt()));
    }

    //4.ch tiet encounter
    @GetMapping("/encounters/{id}")
    public ResponseEntity<EncounterDetailResponse> getEncounterDetail(@PathVariable Long id) {
        EncounterDetailResponse dto = encounterDetailService.getEncounterDetailForPatient(id);
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/account/change-password")
    public ResponseEntity<String> changePassword(@RequestBody ChangePasswordRequest request) {
        portalService.changePassword(request);
        return ResponseEntity.ok("Đổi mật khẩu thành công");
    }

    // API: Cập nhật thông tin cá nhân
    @PutMapping("/account/profile")
    public ResponseEntity<CurrentUserResponse> updateProfile(@RequestBody PatientProfileUpdateRequest request) {
        CurrentUserResponse updatedProfile = portalService.updateMyProfile(request);
        return ResponseEntity.ok(updatedProfile);
    }
}
