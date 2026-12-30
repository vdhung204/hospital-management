package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.*;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.dto.clinical_result.*;

import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class ClinicalOrderService {

    private final ClinicalOrderRepository clinicalOrderRepository;
    private final ClinicalOrderItemRepository clinicalOrderItemRepository;
    private final EncounterAccessService encounterAccess;
    private final SecurityUtils securityUtils;
    private final ServiceItemRepository serviceItemRepository;
    private final LabTestRepository labTestRepository;
    private final ImagingProcedureRepository imagingProcedureRepository;
    private final LabResultRepository labResultRepository;
    private final ImagingResultRepository imagingResultRepository;

    private final StaffRepository staffRepository;

    public ClinicalOrderService(ClinicalOrderRepository clinicalOrderRepository,
                                ClinicalOrderItemRepository clinicalOrderItemRepository,
                                EncounterAccessService encounterAccess, SecurityUtils securityUtils,
                                ServiceItemRepository serviceItemRepository,
                                LabTestRepository labTestRepository,
                                ImagingProcedureRepository imagingProcedureRepository,
                                LabResultRepository labResultRepository,
                                ImagingResultRepository imagingResultRepository,
                                StaffRepository staffRepository) {
        this.clinicalOrderRepository = clinicalOrderRepository;
        this.clinicalOrderItemRepository = clinicalOrderItemRepository;
        this.encounterAccess = encounterAccess;
        this.securityUtils = securityUtils;
        this.serviceItemRepository = serviceItemRepository;
        this.labTestRepository = labTestRepository;
        this.imagingProcedureRepository = imagingProcedureRepository;
        this.labResultRepository = labResultRepository;
        this.imagingResultRepository = imagingResultRepository;
        this.staffRepository = staffRepository;
    }

    // ---------------- Tạo y lệnh cho 1 encounter ----------------
    public ClinicalOrderResponse createOrder(Long encounterId, ClinicalOrderCreateRequest req) {
        Encounter enc = encounterAccess.getEditableEncounter(encounterId);

        ClinicalOrder order = new ClinicalOrder();
        order.setEncounter(enc);
        order.setOrderedBy(enc.getDoctorId());
        order.setStatus("ORDERED");
        order.setCreatedAt(LocalDateTime.now());

        ClinicalOrder savedOrder = clinicalOrderRepository.save(order);

        // tạo items
        if (req.getItems() != null) {
            for (ClinicalOrderItemRequest itemReq : req.getItems()) {
                ClinicalOrderItem item = new ClinicalOrderItem();
                item.setClinicalOrder(savedOrder);
                item.setItemType(itemReq.getItemType());
                item.setServiceItemId(itemReq.getServiceItemId());
                item.setLabTestId(itemReq.getLabTestId());
                item.setImagingProcedureId(itemReq.getImagingProcedureId());
                item.setStatus("ORDERED");
                clinicalOrderItemRepository.save(item);
            }
        }

        return mapOrderToResponse(savedOrder);
    }

    // ---------------- Lấy danh sách y lệnh theo encounter ----------------
    public List<ClinicalOrderResponse> getOrdersByEncounter(Long encounterId) {
        encounterAccess.getAssignedEncounter(encounterId);
        return clinicalOrderRepository.findByEncounter_Id(encounterId)
                .stream()
                .map(this::mapOrderToResponse)
                .collect(Collectors.toList());
    }

    // ---------------- Lấy chi tiết 1 y lệnh ----------------
    public ClinicalOrderResponse getOrder(Long orderId) {
        ClinicalOrder order = clinicalOrderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy chỉ định!"));
        encounterAccess.getAssignedEncounter(order.getEncounter().getId());
        return mapOrderToResponse(order);
    }

    private ClinicalOrderItem getItem(Long id, String type, boolean writing) {
        ClinicalOrderItem item = (writing ? clinicalOrderItemRepository.findForUpdate(id)
                : clinicalOrderItemRepository.findById(id))
                .orElseThrow(() -> new AppException(404, "Không tìm thấy mục chỉ định!"));
        Encounter encounter = item.getClinicalOrder().getEncounter();
        if (!type.equals(item.getItemType()) || !Boolean.FALSE.equals(encounter.getIsDeleted())) {
            throw new AppException(404, "Không tìm thấy mục chỉ định!");
        }
        if (!writing) {
            encounterAccess.getAssignedEncounter(encounter.getId());
        } else if (!"IN_PROGRESS".equals(encounter.getStatus()) || !"ORDERED".equals(item.getStatus())) {
            throw new AppException(409, "Chỉ định không còn chờ kết quả!");
        }
        return item;
    }

    private Long currentTechnicianId() {
        if (!securityUtils.hasRole("TECHNICIAN")) {
            throw new AppException(403, "Chỉ kỹ thuật viên được nhập kết quả!");
        }
        return staffRepository.findByUser_Id(securityUtils.getCurrentUserId())
                .filter(s -> Boolean.FALSE.equals(s.getIsDeleted()) && Boolean.TRUE.equals(s.getIsActive()))
                .map(Staff::getId)
                .orElseThrow(() -> new AppException(403, "Không có hồ sơ nhân viên đang hoạt động!"));
    }

    public LabResultResponse addLabResult(Long orderItemId, LabResultCreateRequest req) {
        Long technicianId = currentTechnicianId();
        ClinicalOrderItem item = getItem(orderItemId, "LAB_TEST", true);
        LabResult result = new LabResult();
        result.setClinicalOrderItem(item);
        result.setParameterName(req.getParameterName());
        result.setResultValue(req.getResultValue());
        result.setUnit(req.getUnit());
        result.setRefLow(req.getRefLow());
        result.setRefHigh(req.getRefHigh());
        result.setAbnormalFlag(req.getAbnormalFlag());
        result.setValidatedBy(technicianId);
        result.setValidatedAt(LocalDateTime.now());

        LabResult saved = labResultRepository.save(result);

        // có thể cập nhật status item -> DONE
        item.setStatus("DONE");
        clinicalOrderItemRepository.save(item);

        return mapLabResultToResponse(saved);
    }

    public List<LabResultResponse> getLabResultsByOrderItem(Long orderItemId) {
        getItem(orderItemId, "LAB_TEST", false);
        return labResultRepository.findByClinicalOrderItem_Id(orderItemId)
                .stream()
                .map(this::mapLabResultToResponse)
                .collect(Collectors.toList());
    }

    // ----------------- Mapping helpers -----------------

    private ClinicalOrderResponse mapOrderToResponse(ClinicalOrder order) {
        ClinicalOrderResponse dto = new ClinicalOrderResponse();
        dto.setId(order.getId());
        dto.setEncounterId(order.getEncounter().getId());
        dto.setOrderedBy(order.getOrderedBy());
        dto.setStatus(order.getStatus());
        dto.setCreatedAt(order.getCreatedAt());

        List<ClinicalOrderItem> items = clinicalOrderItemRepository.findByClinicalOrder_Id(order.getId());
        List<ClinicalOrderItemResponse> itemDtos = items.stream()
                .map(this::mapOrderItemToResponse)
                .collect(Collectors.toList());

        dto.setItems(itemDtos);
        return dto;
    }

    private ClinicalOrderItemResponse mapOrderItemToResponse(ClinicalOrderItem item) {
        ClinicalOrderItemResponse dto = new ClinicalOrderItemResponse();
        dto.setId(item.getId());
        dto.setItemType(item.getItemType());
        dto.setServiceItemId(item.getServiceItemId());
        dto.setLabTestId(item.getLabTestId());
        dto.setImagingProcedureId(item.getImagingProcedureId());
        dto.setStatus(item.getStatus());

        serviceItemRepository.findById(item.getServiceItemId())
                .ifPresent(si -> dto.setServiceItemName(si.getName()));

        if (item.getLabTestId() != null) {
            labTestRepository.findById(item.getLabTestId())
                    .ifPresent(lt -> dto.setLabTestName(lt.getName()));
        }
        if (item.getImagingProcedureId() != null) {
            imagingProcedureRepository.findById(item.getImagingProcedureId())//Math.toIntExact(item.getImagingProcedureId())
                    .ifPresent(ip -> dto.setImagingProcedureName(ip.getName()));
        }

        ClinicalOrder order = item.getClinicalOrder();
        if (order != null) {
            dto.setOrderedAt(order.getCreatedAt());

            // Lấy Bác sĩ
            if (order.getOrderedBy() != null) {
                staffRepository.findById(order.getOrderedBy())
                        .ifPresent(staff -> dto.setDoctorName(staff.getFullName()));
            }

            // Lấy Bệnh nhân (Thông qua Encounter)
            Encounter enc = order.getEncounter();
            if (enc != null && enc.getPatient() != null) {
                Patient p = enc.getPatient();
                dto.setPatientName(p.getFullName());
                dto.setPatientCode(p.getPatientCode());
                dto.setPatientGender(p.getGender());
                // Tính tuổi sơ bộ
                if (p.getDateOfBirth() != null) {
                    dto.setPatientDob(p.getDateOfBirth());
                }
            }
        }

        return dto;
    }

    private LabResultResponse mapLabResultToResponse(LabResult lr) {
        LabResultResponse dto = new LabResultResponse();
        dto.setId(lr.getId());
        dto.setClinicalOrderItemId(lr.getClinicalOrderItem().getId());
        dto.setParameterName(lr.getParameterName());
        dto.setResultValue(lr.getResultValue());
        dto.setUnit(lr.getUnit());
        dto.setRefLow(lr.getRefLow());
        dto.setRefHigh(lr.getRefHigh());
        dto.setAbnormalFlag(lr.getAbnormalFlag());
        dto.setValidatedBy(lr.getValidatedBy());
        dto.setValidatedAt(lr.getValidatedAt());
        return dto;
    }

    // ----- Nhập kết quả CĐHA cho 1 order item -----
    public ImagingResultResponse addImagingResult(Long orderItemId, ImagingResultCreateRequest req) {
        Long technicianId = currentTechnicianId();
        ClinicalOrderItem item = getItem(orderItemId, "IMG_PROC", true);

        List<ImagingResult> existingList = imagingResultRepository.findByClinicalOrderItem_Id(item.getId());
        if (!existingList.isEmpty()) {
            throw new AppException(409, "Chỉ định này đã có kết quả hình ảnh!");
        }
        ImagingResult ir = new ImagingResult();
        ir.setClinicalOrderItem(item);

        ir.setReportText(req.getReportText());
        ir.setImpression(req.getImpression());
        ir.setRadiologistId(technicianId);
        ir.setPacsStudyUid(req.getPacsStudyUid());
        ir.setViewerUrl(req.getViewerUrl());

        ImagingResult saved = imagingResultRepository.save(ir);

        // Có thể cập nhật trạng thái item sang DONE (nếu muốn)
        item.setStatus("DONE");
        clinicalOrderItemRepository.save(item);

        return mapImagingResultToResponse(saved);
    }

    public java.util.List<ImagingResultResponse> getImagingResultsByOrderItem(Long orderItemId) {
        getItem(orderItemId, "IMG_PROC", false);
        return imagingResultRepository.findByClinicalOrderItem_Id(orderItemId)
                .stream()
                .map(this::mapImagingResultToResponse)
                .collect(java.util.stream.Collectors.toList());
    }

    // ----- Mapping helper -----
    private ImagingResultResponse mapImagingResultToResponse(ImagingResult ir) {
        ImagingResultResponse dto = new ImagingResultResponse();
        dto.setId(ir.getId());
        dto.setClinicalOrderItemId(ir.getClinicalOrderItem().getId());
        dto.setReportText(ir.getReportText());
        dto.setImpression(ir.getImpression());
        dto.setRadiologistId(ir.getRadiologistId());
        dto.setPacsStudyUid(ir.getPacsStudyUid());
        dto.setViewerUrl(ir.getViewerUrl());
        return dto;
    }

    @Transactional(readOnly = true)
    public List<ClinicalOrderItemResponse> getPendingLabTests() {
        return pendingItems("LAB_TEST");
    }

    @Transactional(readOnly = true)
    public List<ClinicalOrderItemResponse> getPendingImaging() {
        return pendingItems("IMG_PROC");
    }

    private List<ClinicalOrderItemResponse> pendingItems(String type) {
        boolean all = securityUtils.hasRole("ADMIN") || securityUtils.hasRole("TECHNICIAN");
        Long doctorId = all ? null : encounterAccess.getCurrentDoctorId();
        return clinicalOrderItemRepository.findPendingItems(type, doctorId)
                .stream()
                .map(this::mapOrderItemToResponse)
                .toList();
    }
}
