package com.hospital.hospitalmis.service.impl;

import com.hospital.hospitalmis.service.BillingLedger;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.prescription.*;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.EncounterAccessService;
import com.hospital.hospitalmis.service.PrescriptionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class PrescriptionServiceImpl implements PrescriptionService {

    private final EncounterAccessService encounterAccessService;
    private final PrescriptionRepository prescriptionRepository;
    private final PrescriptionItemRepository prescriptionItemRepository;
    private final EncounterRepository encounterRepository;
    private final StaffRepository staffRepository;
    private final DrugRepository drugRepository;
    private final SecurityUtils securityUtils;

    private final BillingLedger ledger;

    public PrescriptionServiceImpl(
            EncounterAccessService encounterAccessService,
            PrescriptionRepository prescriptionRepository,
            PrescriptionItemRepository prescriptionItemRepository,
            EncounterRepository encounterRepository,
            StaffRepository staffRepository,
            DrugRepository drugRepository,
            SecurityUtils securityUtils, BillingLedger ledger) {
        this.ledger = ledger;
        this.encounterAccessService = encounterAccessService;
        this.prescriptionRepository = prescriptionRepository;
        this.prescriptionItemRepository = prescriptionItemRepository;
        this.encounterRepository = encounterRepository;
        this.staffRepository = staffRepository;
        this.drugRepository = drugRepository;
        this.securityUtils = securityUtils;
    }

    private PrescriptionItemDto toItemDto(PrescriptionItem item) {
        PrescriptionItemDto dto = new PrescriptionItemDto();
        dto.setId(item.getId());
        dto.setDose(item.getDose());
        dto.setFrequency(item.getFrequency());
        dto.setDurationDays(item.getDurationDays());
        dto.setQuantity(item.getQuantity());

        Drug drug = item.getDrug();
        if (drug != null) {
            dto.setDrugId(drug.getId());
            dto.setDrugCode(drug.getCode());
            dto.setDrugName(drug.getName());
            dto.setForm(drug.getForm());
            dto.setStrength(drug.getStrength());
        }

        return dto;
    }

    private PrescriptionDetailDto toDetailDto(Prescription p) {
        PrescriptionDetailDto dto = new PrescriptionDetailDto();
        dto.setId(p.getId());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setStatus(p.getStatus());

        if (p.getEncounter() != null) {
            dto.setEncounterId(p.getEncounter().getId());
        }

        if (p.getPrescriber() != null) {
            dto.setPrescriberId(p.getPrescriber().getId());
            dto.setPrescriberName(p.getPrescriber().getFullName()); // field trong Staff
        }

        List<PrescriptionItemDto> itemDtos = p.getItems().stream().map(this::toItemDto).toList();
        dto.setItems(itemDtos);
        return dto;
    }

    @Override
    public PrescriptionDetailDto createPrescription(Long encounterId, PrescriptionCreateRequest request) {

        Encounter encounter = encounterAccessService.getEditableEncounter(encounterId);
        validatePrescription(request);
        Prescription prescription = prescriptionRepository.findByEncounterIdForUpdate(encounterId)
                .stream()
                .findFirst()
                .orElse(null);
        if (prescription == null) {
            Staff prescriber = staffRepository.findByIdAndIsDeletedFalse(encounterAccessService.getCurrentDoctorId())
                    .orElseThrow(() -> new AppException(404, "Bác sĩ không tồn tại!"));

            prescription = new Prescription();
            prescription.setEncounter(encounter);
            prescription.setPrescriber(prescriber);
            prescription.setCreatedAt(LocalDateTime.now());
            prescription.setStatus("ACTIVE");
            prescription = prescriptionRepository.save(prescription);
        } else {
            if (!"ACTIVE".equals(prescription.getStatus())) {
                throw new AppException(409, "Trạng thái đơn thuốc không hợp lệ!");
            }
            prescription.getItems().clear();
            // prescription.setCreatedAt(LocalDateTime.now());
        }
        for (PrescriptionItemRequest itemReq : request.getItems()) {
            Drug drug = drugRepository.findByIdAndIsDeletedFalse(itemReq.getDrugId())
                    .orElseThrow(() -> new AppException(404, "Drug not found: " + itemReq.getDrugId()));
            PrescriptionItem item = new PrescriptionItem();
            item.setPrescription(prescription);
            item.setDrug(drug);
            item.setDose(itemReq.getDose());
            item.setFrequency(itemReq.getFrequency());
            item.setDurationDays(itemReq.getDurationDays());
            item.setQuantity(itemReq.getQuantity());
            prescription.addItem(item);

        }
        return toDetailDto(prescription);

    }

    private void validatePrescription(PrescriptionCreateRequest request) {
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(400, "Đơn thuốc trống!");
        } else {
            for (PrescriptionItemRequest item : request.getItems()) {
                if (item == null) {
                    throw new AppException(400, "Item trống!");
                }
                if (item.getDrugId() == null
                        || item.getDrugId() <= 0) {
                    throw new AppException(
                            400,
                            "Mã thuốc không hợp lệ!");
                }
                if (item.getQuantity() == null || item.getQuantity() <= 0) {
                    throw new AppException(400, "Số lượng không hợp lệ!");
                }
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PrescriptionDetailDto getById(Long id) {
        Prescription p = prescriptionRepository.findById(id)
                .orElseThrow(() -> new AppException(404, "Prescription not found"));
        if (securityUtils.hasRole("ADMIN") || securityUtils.hasRole("PHARMACIST")) {
            return toDetailDto(p);

        } else if (securityUtils.hasRole("DOCTOR")) {
            encounterAccessService.getAssignedEncounter(p.getEncounter().getId());
            return toDetailDto(p);
        } else {

            throw new AppException(403, "Bạn không có quyền truy cập!");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PrescriptionDetailDto> getByEncounter(Long encounterId) {
        validatePrescriptionReadAccess(encounterId);
        return prescriptionRepository.findByEncounter_Id(encounterId)
                .stream()
                .map(this::toDetailDto)
                .toList();
    }

    private void validatePrescriptionReadAccess(Long encounterId) {

        if (securityUtils.hasRole("ADMIN") || securityUtils.hasRole("PHARMACIST")) {
            return;
        }

        if (securityUtils.hasRole("DOCTOR")) {
            encounterAccessService.getAssignedEncounter(encounterId);
            return;
        }

        if (securityUtils.hasRole("PATIENT")) {
            encounterAccessService.getPatientEncounter(encounterId);
            return;
        }

        throw new AppException(403, "Bạn không có quyền xem đơn thuốc!");
    }

    @Override
    @Transactional(readOnly = true)
    public List<PrescriptionDetailDto> getPendingPrescriptions() {
        var pending = prescriptionRepository.findPendingPrescriptions();
        var cleared = ledger.paidVisits(pending.stream().map(p -> p.getEncounter().getId()).distinct().toList());
        return pending.stream().map(p -> {
            var dto = toDetailDto(p);
            dto.setPaymentCleared(cleared.contains(dto.getEncounterId()));
            return dto;
        }).toList();
    }

    @Override
    public PrescriptionDetailDto cancelPrescription(Long id) {
        Prescription p = prescriptionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(404, "Prescription not found"));
        Long encounterId = p.getEncounter().getId();
        encounterAccessService.getEditableEncounter(encounterId);
        if (!"ACTIVE".equals(p.getStatus())) {
            throw new AppException(409, "Trạng thái hiện tại không hợp lệ!");
        }
        p.setStatus("CANCELLED");
        Prescription saved = prescriptionRepository.save(p);
        return toDetailDto(saved);
    }
}
