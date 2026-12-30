package com.hospital.hospitalmis.service.impl;

import com.hospital.hospitalmis.service.BillingLedger;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.pharmacy.DispenseCreateRequest;
import com.hospital.hospitalmis.dto.pharmacy.DispenseDetailDto;
import com.hospital.hospitalmis.dto.pharmacy.DispenseItemCreateRequest;
import com.hospital.hospitalmis.dto.pharmacy.DispenseItemDto;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.service.DispenseService;
import com.hospital.hospitalmis.service.StaffAccessService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collector;
import java.util.stream.Collectors;

@Service
@Transactional
public class DispenseServiceImpl implements DispenseService {

    private final DispenseRepository dispenseRepository;
    private final DispenseItemRepository dispenseItemRepository;
    private final StockTransactionRepository stockTransactionRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final DrugBatchRepository drugBatchRepository;
    private final StaffAccessService staffAccessService;

    private final BillingLedger ledger;

    public DispenseServiceImpl(
            DispenseRepository dispenseRepository,
            DispenseItemRepository dispenseItemRepository,
            StockTransactionRepository stockTransactionRepository,
            PrescriptionRepository prescriptionRepository,
            DrugBatchRepository drugBatchRepository,
            StaffAccessService staffAccessService, BillingLedger ledger) {
        this.ledger = ledger;
        this.dispenseRepository = dispenseRepository;
        this.dispenseItemRepository = dispenseItemRepository;
        this.stockTransactionRepository = stockTransactionRepository;
        this.prescriptionRepository = prescriptionRepository;
        this.drugBatchRepository = drugBatchRepository;
        this.staffAccessService = staffAccessService;
    }

    private DispenseItemDto toItemDto(DispenseItem di) {
        DispenseItemDto dto = new DispenseItemDto();
        dto.setId(di.getId());
        dto.setQuantity(di.getQuantity());

        DrugBatch batch = di.getDrugBatch();
        if (batch != null) {
            dto.setBatchId(batch.getId());
            dto.setBatchNumber(batch.getBatchNumber());
            dto.setExpiryDate(batch.getExpiryDate());

            Drug drug = batch.getDrug();
            if (drug != null) {
                dto.setDrugId(drug.getId());
                dto.setDrugCode(drug.getCode());
                dto.setDrugName(drug.getName());
            }
        }

        return dto;
    }

    private DispenseDetailDto toDetailDto(Dispense d, List<DispenseItem> items) {
        DispenseDetailDto dto = new DispenseDetailDto();
        dto.setId(d.getId());
        dto.setDispensedAt(d.getDispensedAt());
        dto.setStatus(d.getStatus());

        if (d.getPrescription() != null) {
            dto.setPrescriptionId(d.getPrescription().getId());
            if (d.getPrescription().getEncounter() != null
                    && d.getPrescription().getEncounter().getPatient() != null) {
                dto.setPatientCode(d.getPrescription().getEncounter().getPatient().getPatientCode());
                dto.setPatientName(d.getPrescription().getEncounter().getPatient().getFullName());
            }
        }

        if (d.getPharmacist() != null) {
            dto.setPharmacistId(d.getPharmacist().getId());
            dto.setPharmacistName(d.getPharmacist().getFullName()); // tuỳ field trong Staff
        }

        dto.setItems(items.stream().map(this::toItemDto).toList());
        return dto;
    }

    @Override
    public DispenseDetailDto createDispense(DispenseCreateRequest request) {

        // BƯỚC 1. Xác định dược sĩ
        Staff pharmacist = staffAccessService.getCurrentPharmacist();

        // BƯỚC 2. Validate request
        validateDispenseRequest(request);

        // BƯỚC 3. Kiểm tra đơn thuốc
        Prescription prescription = getActivePrescription(request.getPrescriptionId());

        ledger.requirePaid(prescription.getEncounter().getId());

        boolean alreadyDispensed = dispenseRepository
                .findByPrescriptionId(prescription.getId())
                .stream()
                .anyMatch(d -> "COMPLETED".equals(d.getStatus()));

        if (alreadyDispensed) {
            throw new AppException(
                    409,
                    "Đơn này đã có phiếu cấp thuốc hoàn tất!");
        }

        List<DispenseItemCreateRequest> sortedItems = request.getItems()
                .stream()
                .sorted(
                        Comparator.comparing(DispenseItemCreateRequest::getDrugBatchId))
                .toList();
        // BƯỚC 4. Lấy ngày hiện tại

        // BƯỚC 5. Chuẩn bị nơi lưu các lô đã kiểm tra
        Map<Long, DrugBatch> batches = new HashMap<>();

        Map<Long, Long> requested = new HashMap<>();

        for (DispenseItemCreateRequest item : sortedItems) {

            Long batchId = item.getDrugBatchId();

            DrugBatch batch = drugBatchRepository
                    .findByIdForUpdate(batchId)
                    .orElseThrow(() -> new AppException(
                            404,
                            "Không tìm thấy lô " + batchId));

            batches.put(batchId, batch);
        }

        LocalDateTime now = LocalDateTime.now();
        // BƯỚC 6. Duyệt và kiểm tra từng lô
        for (DispenseItemCreateRequest item : sortedItems) {
            Long batchId = item.getDrugBatchId();

            DrugBatch batch = batches.get(item.getDrugBatchId());
            validateDrugBatch(batch, item.getQuantity(), now.toLocalDate());

            Long drugId = batch.getDrug().getId();

            requested.merge(drugId, item.getQuantity().longValue(), Long::sum);
        }

        validateDispenseQuantity(prescription, requested);

        Dispense dispense = new Dispense();
        dispense.setPrescription(prescription);
        dispense.setPharmacist(pharmacist);
        dispense.setDispensedAt(now);
        dispense.setStatus("COMPLETED");

        Dispense saved = dispenseRepository.save(dispense);

        List<DispenseItem> details = new ArrayList<>();

        for (DispenseItemCreateRequest item : request.getItems()) {
            DrugBatch batch = batches.get(item.getDrugBatchId());
            int qty = item.getQuantity();

            batch.setQuantityOnHand(batch.getQuantityOnHand() - qty);

            drugBatchRepository.save(batch);

            DispenseItem detail = new DispenseItem();
            detail.setDispense(saved);
            detail.setDrugBatch(batch);
            detail.setQuantity(qty);
            details.add(dispenseItemRepository.save(detail));

            StockTransaction tx = new StockTransaction();
            tx.setDrugBatch(batch);
            tx.setTxnType("OUT");
            tx.setQuantity(-qty);
            tx.setTxnTime(now);
            tx.setReferenceType("DISPENSE");
            tx.setReferenceId(saved.getId());

            stockTransactionRepository.save(tx);
        }

        prescription.setStatus("DONE");
        prescriptionRepository.save(prescription);

        return toDetailDto(saved, details);
    }

    private void validateDispenseQuantity(Prescription prescription, Map<Long, Long> requested) {
        Map<Long, Long> prescribed = new HashMap<>();

        for (PrescriptionItem line : prescription.getItems()) {
            if (line == null
                    || line.getDrug() == null
                    || line.getDrug().getId() == null
                    || line.getQuantity() == null
                    || line.getQuantity() <= 0) {
                throw new AppException(
                        409,
                        "Đơn có dòng thuốc không hợp lệ!");
            }
            Long drugId = line.getDrug().getId();

            prescribed.merge(drugId, line.getQuantity().longValue(), Long::sum);
        }
        if (!prescribed.equals(requested)) {
            throw new AppException(409, "Phải cấp đúng thuốc và đủ số lượng của từng thuốc trong đơn!");
        }
    }

    private void validateDispenseRequest(DispenseCreateRequest request) {
        if (request == null || request.getPrescriptionId() == null || request.getPrescriptionId() <= 0) {
            throw new AppException(400, "Mã đơn thuốc không hợp lệ!");
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(400, "Chưa chọn lô thuốc để cấp!");
        }
        Set<Long> batchIds = new HashSet<>();
        for (DispenseItemCreateRequest item : request.getItems()) {
            if (item == null || item.getDrugBatchId() == null || item.getDrugBatchId() <= 0) {
                throw new AppException(400, "Mã lô thuốc không hợp lệ!");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new AppException(400, "Số lượng cấp phải lớn hơn 0!");
            }
            if (!batchIds.add(item.getDrugBatchId())) {
                throw new AppException(400, "Lô thuốc bị lặp trong yêu cầu!");
            }
        }
    }

    private Prescription getActivePrescription(Long prescriptionId) {
        Prescription prescription = prescriptionRepository.findByIdForUpdate(prescriptionId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy đơn thuốc!"));

        Encounter encounter = prescription.getEncounter();
        if (encounter == null || !Boolean.FALSE.equals(encounter.getIsDeleted())) {
            throw new AppException(404, "Không tìm thấy lượt khám!");
        }
        if (!"COMPLETED".equals(encounter.getStatus())) {
            throw new AppException(
                    409,
                    "Chỉ được cấp thuốc khi lượt khám đã hoàn thành!");
        }
        if (!"ACTIVE".equals(prescription.getStatus())) {
            throw new AppException(409, "Chỉ được cấp thuốc cho đơn ACTIVE!");
        }
        if (prescription.getItems() == null || prescription.getItems().isEmpty()) {
            throw new AppException(409, "Đơn không có thuốc!");
        }
        return prescription;
    }

    private void validateDrugBatch(DrugBatch batch, Integer requestedQuantity, LocalDate today) {
        if (batch == null || !Boolean.FALSE.equals(batch.getIsDeleted())) {
            throw new AppException(404, "Không tìm thấy lô thuốc!");
        }
        Drug drug = batch.getDrug();
        if (drug == null || drug.getId() == null || !Boolean.FALSE.equals(drug.getIsDeleted())) {
            throw new AppException(409, "Lô không liên kết với thuốc đang hoạt động!");
        }
        if (batch.getExpiryDate() == null) {
            throw new AppException(409, "Lô thuốc thiếu hạn sử dụng!");
        }
        if (batch.getExpiryDate().isBefore(today)) {
            throw new AppException(409, "Lô thuốc đã hết hạn!");
        }
        // Số lượng yêu cầu đã được kiểm tra ở validateDispenseRequest.
        if (batch.getQuantityOnHand() == null || batch.getQuantityOnHand() < requestedQuantity) {
            throw new AppException(409, "Lô thuốc không đủ tồn kho!");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public DispenseDetailDto getById(Long id) {
        Dispense d = dispenseRepository.findDetailById(id)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy phiếu cấp thuốc!"));
        // lazy load items
        List<DispenseItem> items = dispenseItemRepository.findByDispense_Id(id);
        return toDetailDto(d, items);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DispenseDetailDto> getByPrescription(Long prescriptionId) {
        List<Dispense> list = dispenseRepository.findDetailsByPrescription_Id(prescriptionId);
        return mapDispenseDetailDtos(list);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DispenseDetailDto> getAll() {

        List<Dispense> dispenses = dispenseRepository
                .findAllByOrderByDispensedAtDesc();

        return mapDispenseDetailDtos(dispenses);
    }

    private List<DispenseDetailDto> mapDispenseDetailDtos(List<Dispense> dispenses) {
        if (dispenses.isEmpty()) {
            return List.of();
        }

        List<Long> dispensesId = dispenses.stream()
                .map(Dispense::getId)
                .toList();

        List<DispenseItem> items = dispenseItemRepository
                .findByDispense_IdIn(dispensesId);
        Map<Long, List<DispenseItem>> itemsByDispenseId = items.stream()
                .collect(
                        Collectors.groupingBy(
                                item -> item.getDispense().getId()));

        return dispenses.stream()
                .map(d -> toDetailDto(
                        d,
                        itemsByDispenseId.getOrDefault(d.getId(), List.of())))
                .toList();
    }
}
