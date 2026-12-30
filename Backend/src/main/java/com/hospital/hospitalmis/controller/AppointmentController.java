package com.hospital.hospitalmis.controller;

import org.springframework.security.access.prepost.PreAuthorize;

import com.hospital.hospitalmis.dto.appointment.AppointmentByDoctorRequest;
import com.hospital.hospitalmis.dto.appointment.AppointmentDetailDto;
import com.hospital.hospitalmis.dto.appointment.AppointmentListItem;
import com.hospital.hospitalmis.dto.appointment.AppointmentRequest;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.AppointmentService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/appointments")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final SecurityUtils securityUtils;

    public AppointmentController(AppointmentService appointmentService,
                                 SecurityUtils securityUtils) {
        this.appointmentService = appointmentService;
        this.securityUtils = securityUtils;
    }

    @PostMapping
    public ResponseEntity<AppointmentDetailDto> create(@RequestBody AppointmentRequest request) {
        return ResponseEntity.ok(appointmentService.create(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AppointmentDetailDto> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(appointmentService.getById(id));
    }

    @GetMapping
    public ResponseEntity<List<AppointmentListItem>> search(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status
    ) {
        List<AppointmentListItem> result = appointmentService.search(
                patientId, departmentId, doctorId, fromDate, toDate, status
        );
        return ResponseEntity.ok(result);
    }

    @PreAuthorize("hasRole('PATIENT')")
    @PostMapping("/self/by-doctor")
    public ResponseEntity<AppointmentDetailDto> createForSelfByDoctor(
            @RequestBody AppointmentByDoctorRequest request
    ) {
        Long patientId = securityUtils.getCurrentPatientId();
        AppointmentDetailDto dto = appointmentService.createForPatientByDoctor(
                patientId,
                request.getDoctorId(), null,
                request.getScheduledAt()
        );
        return ResponseEntity.ok(dto);
    }

    // Thêm API này để Lễ tân bấm "Tiếp đón"
    @PostMapping("/{id}/check-in")
    public ResponseEntity<Long> checkIn(@PathVariable Long id) {
        // Trả về encounterId vừa tạo
        return ResponseEntity.ok(appointmentService.checkIn(id));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'PATIENT')")
    @PostMapping("/{id}/cancel")
    public ResponseEntity<AppointmentDetailDto> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(appointmentService.cancel(id));
    }

    @PostMapping("/{id}/done")
    public ResponseEntity<AppointmentDetailDto> markDone(@PathVariable Long id) {
        return ResponseEntity.ok(appointmentService.markDone(id));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'PATIENT')")
    @GetMapping("/doctors/{doctorId}/slots")
    public ResponseEntity<List<String>> getDoctorSlots(
            @PathVariable Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(appointmentService.getDoctorAvailableSlots(doctorId, date));
    }


}
