package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.*;
import com.hospital.hospitalmis.dto.encounter.EncounterVitalsUpdate;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.enums.EncounterStatus;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.SecurityUtils;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class EncounterService {

    private final ReceptionService reception;
    private final EncounterRepository encounterRepository;
    private final EncounterDiagnosisRepository encounterDiagnosisRepository;
    private final ClinicalNoteRepository clinicalNoteRepository;
    private final ICD10CodeRepository icd10CodeRepository;
    private final AuditLogService auditLogService;
    private final EncounterAccessService encounterAccessService;
    private final SecurityUtils securityUtils;

    public EncounterService(EncounterRepository encounterRepository, ReceptionService reception,
            EncounterDiagnosisRepository encounterDiagnosisRepository,
            ClinicalNoteRepository clinicalNoteRepository,
            ICD10CodeRepository icd10CodeRepository,
            AuditLogService auditLogService,
            EncounterAccessService encounterAccessService,
            SecurityUtils securityUtils) {
        this.reception = reception;
        this.encounterRepository = encounterRepository;
        this.encounterDiagnosisRepository = encounterDiagnosisRepository;
        this.clinicalNoteRepository = clinicalNoteRepository;
        this.icd10CodeRepository = icd10CodeRepository;
        this.auditLogService = auditLogService;
        this.encounterAccessService = encounterAccessService;
        this.securityUtils = securityUtils;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public EncounterResponse createEncounter(EncounterCreateRequest req) {
        Encounter saved = reception.admit(req.getAppointmentId(), req);
        auditLogService.log(
                "CREATE",
                "Encounter",
                saved.getId(),
                "Tạo lượt khám mới cho BN: " + saved.getPatient().getPatientCode());
        return mapToResponse(saved);
    }

    public void updateStatus(Long id, String newStatus) {
        // 1. Lấy lượt khám thuộc bác sĩ hiện tại
        Encounter enc = encounterAccessService.getAssignedEncounter(id);
        // 2. Chuyển trạng thái yêu cầu thành Enum
        EncounterStatus status = EncounterStatus.fromString(newStatus);
        // 3. Kiểm tra trạng thái hiện tại từ database
        EncounterStatus statusInDB = EncounterStatus.fromString(enc.getStatus());
        // 4. Nếu hai trạng thái giống nhau → return
        if (status == statusInDB) {
            return;
        }
        // 5. Kiểm tra canTransitionTo()
        // 6. Nếu không hợp lệ → AppException 409
        if (!statusInDB.canTransitionTo(status)) {
            throw new AppException(409, "Trạng thái không hợp lệ!");
        }

        // 7. Cập nhật trạng thái
        // 8. Lưu database
        // 9. Ghi Audit Log khi thực sự có thay đổi
        String oldStatus = enc.getStatus();
        enc.setStatus(status.name());
        encounterRepository.save(enc);
        auditLogService.log(
                "UPDATE_STATUS",
                "Encounter",
                id,
                String.format("Đổi trạng thái từ %s sang %s", oldStatus, status.name()));
    }

    // Hàm Soft Delete
    public void deleteEncounter(Long id) {
        Encounter enc = encounterRepository.findById(id)
                .orElseThrow(() -> new AppException(404, "Not found"));
        enc.setIsDeleted(true); // Đánh dấu xóa
        encounterRepository.save(enc);
    }

    // Lấy chi tiết 1 Encounter
    @Transactional(readOnly = true)
    public EncounterResponse getEncounter(Long id) {
        Encounter enc;
        // Kiểm tra vai trò được phép
        // Nếu ADMIN hoặc RECEPTIONIST
        // Tìm lượt khám chưa xóa
        if (securityUtils.hasRole("ADMIN") || securityUtils.hasRole("RECEPTIONIST")) {
            enc = encounterRepository.findByIdAndIsDeletedFalse(id)
                    .orElseThrow(() -> new AppException(404, "Không tìm thấy lượt khám!"));
        }
        // Nếu DOCTOR
        // Gọi EncounterAccessService
        else {
            if (securityUtils.hasRole("DOCTOR")) {
                enc = encounterAccessService.getAssignedEncounter(id);
            } else {
                throw new AppException(403, "Bạn không được phép truy cập!");
            }
        }
        return mapToResponse(enc);

    }

    // Lịch sử khám theo bệnh nhân
    @Transactional(readOnly = true)
    public List<EncounterResponse> getEncountersByPatient(Long patientId) {
        List<Encounter> encounters;
        if (securityUtils.hasRole("ADMIN")) {
            encounters = encounterRepository.findByPatient_IdAndIsDeletedFalse(patientId);
        } else {
            if (securityUtils.hasRole("DOCTOR")) {
                encounters = encounterRepository.findByPatient_IdAndDoctorIdAndIsDeletedFalse(patientId,
                        encounterAccessService.getCurrentDoctorId());
            } else {
                throw new AppException(403, "Bạn không được phép truy cập");
            }
        }
        return encounters.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public List<EncounterResponse> search(String keyword, Long departmentId, String status, LocalDate fromDate,
            LocalDate toDate) {
        // Xử lý ngày giờ: từ đầu ngày fromDate đến cuối ngày toDate
        LocalDateTime start = (fromDate != null) ? fromDate.atStartOfDay()
                : LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).minusMonths(1).atStartOfDay();
        LocalDateTime end = (toDate != null) ? toDate.atTime(LocalTime.MAX) : LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).atTime(LocalTime.MAX);

        List<Encounter> list = encounterRepository.searchEncounters(keyword, departmentId, status, start, end);

        return list.stream()
                .map(this::mapToResponse) // Tái sử dụng hàm map có sẵn [cite: 570]
                .collect(Collectors.toList());
    }

    // Map Entity -> DTO
    private EncounterResponse mapToResponse(Encounter enc) {
        EncounterResponse dto = new EncounterResponse();
        dto.setId(enc.getId());

        if (enc.getPatient() != null) {
            dto.setPatientId(enc.getPatient().getId());
            dto.setPatientCode(enc.getPatient().getPatientCode());
            dto.setPatientName(enc.getPatient().getFullName());
            dto.setParientGender(enc.getPatient().getGender());
            dto.setPatientDob(enc.getPatient().getDateOfBirth());
        }

        if (enc.getDepartment() != null) {
            dto.setDepartmentId(enc.getDepartment().getId());
            dto.setDepartmentName(enc.getDepartment().getName());
        }

        dto.setDoctorId(enc.getDoctorId());
        dto.setEncounterType(enc.getEncounterType());
        dto.setVisitDate(enc.getVisitDate());
        dto.setStatus(enc.getStatus());
        dto.setQueueNumber(enc.getQueueNumber());
        if (enc.getHeight() != null) {
            dto.setHeight(enc.getHeight());
        }
        if (enc.getWeight() != null) {
            dto.setWeight(enc.getWeight());
        }
        if (enc.getBloodPressure() != null) {
            dto.setBloodPressure(enc.getBloodPressure());
        }
        if (enc.getPulse() != null) {
            dto.setPulse(enc.getPulse());
        }
        if (enc.getTemperature() != null) {
            dto.setTemperature(enc.getTemperature());
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public List<EncounterResponse> getHistoryByPatient(Long patientId) {
        return encounterRepository.findByPatient_IdAndIsDeletedFalseOrderByVisitDateDesc(patientId)
                .stream()
                .map(enc -> {
                    EncounterResponse dto = mapToResponse(enc);
                    if (enc.getDoctor() != null) {
                        dto.setDoctorName(enc.getDoctor().getFullName());
                    }
                    return dto;
                })
                .toList();
    }

    // create clinical note
    public ClinicalNoteResponse addNote(Long encounterId, ClinicalNoteCreateRequest req) {
        Encounter enc = encounterAccessService.getEditableEncounter(encounterId);

        ClinicalNote note = new ClinicalNote();
        note.setEncounter(enc);
        note.setNoteType(req.getNoteType());
        note.setContent(req.getContent());
        note.setCreatedBy(securityUtils.getCurrentUserId());
        note.setCreatedAt(LocalDateTime.now());

        ClinicalNote saved = clinicalNoteRepository.save(note);
        return mapNoteToResponse(saved);
    }

    public List<ClinicalNoteResponse> getNotesByEncounter(Long encounterId) {
        encounterAccessService.getAssignedEncounter(encounterId);
        return clinicalNoteRepository.findByEncounter_IdOrderByCreatedAtAsc(encounterId)
                .stream()
                .map(this::mapNoteToResponse)
                .collect(Collectors.toList());
    }

    private ClinicalNoteResponse mapNoteToResponse(ClinicalNote note) {
        ClinicalNoteResponse dto = new ClinicalNoteResponse();
        dto.setId(note.getId());
        dto.setEncounterId(note.getEncounter().getId());
        dto.setNoteType(note.getNoteType());
        dto.setContent(note.getContent());
        dto.setCreatedBy(note.getCreatedBy());
        dto.setCreatedAt(note.getCreatedAt());
        return dto;
    }

    // create dignosis
    public DiagnosisResponse addDiagnosis(Long encounterId, DiagnosisRequest req) {
        Encounter enc = encounterAccessService.getEditableEncounter(encounterId);

        ICD10Code icd = icd10CodeRepository.findById(req.getIcd10Code())
                .orElseThrow(() -> new AppException(404, "ICD10 code not found"));
        EncounterDiagnosis diag = new EncounterDiagnosis();
        diag.setEncounter(enc);
        diag.setIcd10Code(icd);
        diag.setIsPrimary(req.getPrimary() != null ? req.getPrimary() : false);

        EncounterDiagnosis saved = encounterDiagnosisRepository.save(diag);
        return mapDiagToResponse(saved);
    }

    public EncounterResponse updateVitals(Long id, EncounterVitalsUpdate req) {
        Encounter enc = encounterAccessService.getEditableEncounter(id);

        // Chỉ update nếu giá trị gửi lên khác null (Logic PATCH chuẩn)
        if (req.getHeight() != null)
            enc.setHeight(req.getHeight());
        if (req.getWeight() != null)
            enc.setWeight(req.getWeight());
        if (req.getTemperature() != null)
            enc.setTemperature(req.getTemperature());
        if (req.getPulse() != null)
            enc.setPulse(req.getPulse());
        if (req.getBloodPressure() != null)
            enc.setBloodPressure(req.getBloodPressure());

        Encounter saved = encounterRepository.save(enc);
        return mapToResponse(saved);
    }

    public List<DiagnosisResponse> getDiagnosesByEncounter(Long encounterId) {
        encounterAccessService.getAssignedEncounter(encounterId);
        return encounterDiagnosisRepository.findByEncounter_Id(encounterId).stream()
                .map(this::mapDiagToResponse)
                .collect(Collectors.toList());
    }

    private DiagnosisResponse mapDiagToResponse(EncounterDiagnosis d) {
        DiagnosisResponse dto = new DiagnosisResponse();
        dto.setId(d.getId());
        dto.setEncounterId(d.getEncounter().getId());
        if (d.getIcd10Code() != null) {
            dto.setIcd10Code(d.getIcd10Code().getCode());
            dto.setIcd10Name(d.getIcd10Code().getName());
        }
        dto.setPrimary(d.getIsPrimary());
        return dto;
    }

    @Transactional(readOnly = true)
    public List<EncounterResponse> getDoctorQueue() {
        Long doctorId = encounterAccessService.getCurrentDoctorId();
        LocalDateTime start = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).atStartOfDay();
        LocalDateTime end = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).atTime(LocalTime.MAX);

        return encounterRepository.findDoctorQueue(doctorId, start, end)
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
}
