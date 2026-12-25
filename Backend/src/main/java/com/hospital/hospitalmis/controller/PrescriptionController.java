package com.hospital.hospitalmis.controller;

import com.hospital.hospitalmis.dto.prescription.PrescriptionCreateRequest;
import com.hospital.hospitalmis.dto.prescription.PrescriptionDetailDto;
import com.hospital.hospitalmis.service.PrescriptionService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@PreAuthorize("denyAll()")
@RequestMapping("/api")
public class PrescriptionController {

    private final PrescriptionService prescriptionService;

    public PrescriptionController(PrescriptionService prescriptionService) {
        this.prescriptionService = prescriptionService;
    }

    // POST /api/encounters/{encounterId}/prescriptions : tạo đơn mới
    @PreAuthorize("hasRole('DOCTOR')")
    @PostMapping("/encounters/{encounterId}/prescriptions")
    public ResponseEntity<PrescriptionDetailDto> create(
            @PathVariable Long encounterId,
            @RequestBody PrescriptionCreateRequest request
    ) {
        PrescriptionDetailDto dto =
                prescriptionService.createPrescription(encounterId, request);
        return ResponseEntity.ok(dto);
    }

    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PHARMACIST')")
    @GetMapping("/encounters/{encounterId}/prescriptions")
    public ResponseEntity<List<PrescriptionDetailDto>> getByEncounter(
            @PathVariable Long encounterId
    ) {
        return ResponseEntity.ok(prescriptionService.getByEncounter(encounterId));
    }

    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR','PHARMACIST')")
    @GetMapping("/prescriptions/{id}")
    public ResponseEntity<PrescriptionDetailDto> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(prescriptionService.getById(id));
    }

    @PreAuthorize("hasRole('DOCTOR')")
    @PostMapping("/prescriptions/{id}/cancel")
    public ResponseEntity<PrescriptionDetailDto> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(prescriptionService.cancelPrescription(id));
    }

    @PreAuthorize("hasAnyRole('ADMIN','PHARMACIST')")
    @GetMapping("/prescriptions/pending")
    public ResponseEntity<List<PrescriptionDetailDto>> getPending() {
        return ResponseEntity.ok(prescriptionService.getPendingPrescriptions());
    }
}
