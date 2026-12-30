package com.hospital.hospitalmis.controller;

import com.hospital.hospitalmis.dto.patient.PatientCreateRequest;
import com.hospital.hospitalmis.entity.Patient;
import com.hospital.hospitalmis.service.PatientRegistrationService;
import com.hospital.hospitalmis.service.PatientService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/patients")
@PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
public class PatientController {

    private final PatientService patientService;
    private final PatientRegistrationService patientRegistrationService;

    public PatientController(
            PatientService patientService,
            PatientRegistrationService patientRegistrationService) {

        this.patientService = patientService;
        this.patientRegistrationService = patientRegistrationService;
    }

    @GetMapping
    public List<Patient> getAll() {
        return patientService.getAll();
    }

    // @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST','DOCTOR')")
    @GetMapping("/{id}")
    public ResponseEntity<Patient> getById(@PathVariable Long id) {
        return patientService.getById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<Patient> create(@RequestBody PatientCreateRequest request) {
        Patient created = patientRegistrationService.createPatientWithAccount(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Patient> update(@PathVariable Long id, @RequestBody Patient patient) {
        Patient updated = patientService.update(id, patient);
        return ResponseEntity.ok(updated);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        patientService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
