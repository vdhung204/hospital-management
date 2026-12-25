package com.hospital.hospitalmis.controller;

import com.hospital.hospitalmis.dto.*;
import com.hospital.hospitalmis.dto.encounter.EncounterDetailResponse;
import com.hospital.hospitalmis.dto.encounter.EncounterVitalsUpdate;
import com.hospital.hospitalmis.service.EncounterDetailService;
import com.hospital.hospitalmis.service.EncounterService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@PreAuthorize("denyAll()")
public class EncounterController {

    private final EncounterService encounterService;
    private final EncounterDetailService encounterDetailService;

    public EncounterController(EncounterService encounterService,
            EncounterDetailService encounterDetailService) {
        this.encounterService = encounterService;
        this.encounterDetailService = encounterDetailService;
    }

    // POST /api/encounters -> tạo lượt khám mới
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
    @PostMapping("/encounters")
    public ResponseEntity<EncounterResponse> createEncounter(
            @RequestBody EncounterCreateRequest request) {

        EncounterResponse created = encounterService.createEncounter(request);
        return ResponseEntity.ok(created);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/admin/encounters")
    public ResponseEntity<List<EncounterResponse>> searchEncounters(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        return ResponseEntity.ok(encounterService.search(keyword, departmentId, status, fromDate, toDate));
    }

    // GET /api/encounters/{id} -> xem chi tiết 1 Encounter
    @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST','DOCTOR')")
    @GetMapping("/encounters/{id}")
    public ResponseEntity<EncounterResponse> getEncounter(@PathVariable Long id) {
        EncounterResponse dto = encounterService.getEncounter(id);
        return ResponseEntity.ok(dto);
    }

    // GET /api/patients/{patientId}/encounters -> lịch sử khám của 1 bệnh nhân
    @PreAuthorize("hasAnyRole('ADMIN','DOCTOR')")
    @GetMapping("/patients/{patientId}/encounters")
    public ResponseEntity<List<EncounterResponse>> getEncountersByPatient(
            @PathVariable Long patientId) {

        List<EncounterResponse> list = encounterService.getEncountersByPatient(patientId);
        return ResponseEntity.ok(list);
    }

    // POST /api/encounters/{id}/notes -> thêm note
    @PreAuthorize("hasRole('DOCTOR')")
    @PostMapping("/encounters/{id}/notes")
    public ResponseEntity<ClinicalNoteResponse> addNote(
            @PathVariable Long id,
            @RequestBody ClinicalNoteCreateRequest request) {

        ClinicalNoteResponse res = encounterService.addNote(id, request);
        return ResponseEntity.ok(res);
    }

    // GET /api/encounters/{id}/notes -> lấy tất cả note của encounter
    @PreAuthorize("hasRole('DOCTOR')")
    @GetMapping("/encounters/{id}/notes")
    public ResponseEntity<List<ClinicalNoteResponse>> getNotes(@PathVariable Long id) {
        List<ClinicalNoteResponse> list = encounterService.getNotesByEncounter(id);
        return ResponseEntity.ok(list);
    }

    // POST /api/encounters/{id}/diagnoses -> thêm chẩn đoán
    @PreAuthorize("hasRole('DOCTOR')")
    @PostMapping("/encounters/{id}/diagnoses")
    public ResponseEntity<DiagnosisResponse> addDiagnosis(
            @PathVariable Long id,
            @RequestBody DiagnosisRequest request) {

        DiagnosisResponse res = encounterService.addDiagnosis(id, request);
        return ResponseEntity.ok(res);
    }

    // GET /api/encounters/{id}/diagnoses -> danh sách chẩn đoán
    @PreAuthorize("hasRole('DOCTOR')")
    @GetMapping("/encounters/{id}/diagnoses")
    public ResponseEntity<List<DiagnosisResponse>> getDiagnoses(@PathVariable Long id) {
        List<DiagnosisResponse> list = encounterService.getDiagnosesByEncounter(id);
        return ResponseEntity.ok(list);
    }

    // GET /api/encounters/{id}/detail -> gộp full thông tin encounter
    @PreAuthorize("hasRole('DOCTOR')")
    @GetMapping("/encounters/{id}/detail")
    public ResponseEntity<EncounterDetailResponse> getEncounterDetail(@PathVariable Long id) {
        EncounterDetailResponse dto = encounterDetailService.getEncounterDetail(id);
        return ResponseEntity.ok(dto);
    }

    // PUT /api/encounters/{id}/status?status=IN_PROGRESS
    @PreAuthorize("hasRole('DOCTOR')")
    @PutMapping("/encounters/{id}/status")
    public ResponseEntity<Void> updateStatus(
            @PathVariable Long id,
            @RequestParam String status) {
        encounterService.updateStatus(id, status);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/encounters/{id}")
    public ResponseEntity<Void> deleteEncounter(@PathVariable Long id) {
        encounterService.deleteEncounter(id); // Hàm này ta vừa thêm bên Service
        return ResponseEntity.noContent().build();
    }

    // GET /api/encounters/doctor-queue
    @PreAuthorize("hasRole('DOCTOR')")
    @GetMapping("/encounters/doctor-queue")
    public ResponseEntity<List<EncounterResponse>> getDoctorQueue() {
        return ResponseEntity.ok(encounterService.getDoctorQueue());
    }

    @PreAuthorize("hasRole('DOCTOR')")
    @PatchMapping("encounters/{id}/vitals")
    public ResponseEntity<EncounterResponse> updateVitals(
            @PathVariable Long id,
            @RequestBody EncounterVitalsUpdate req) {
        return ResponseEntity.ok(encounterService.updateVitals(id, req));
    }
}
