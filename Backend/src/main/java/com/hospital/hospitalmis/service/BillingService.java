package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.exception.AppException;

import com.hospital.hospitalmis.dto.*;
import com.hospital.hospitalmis.dto.invoice.*;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
public class BillingService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository invoiceLineRepository;
    private final PaymentRepository paymentRepository;
    private final PatientRepository patientRepository;
    private final EncounterRepository encounterRepository;
    private final ServiceItemRepository serviceItemRepository;
    private final TariffRepository tariffRepository;
    private final InsuranceCardRepository insuranceCardRepository;
    private final AuditLogService auditLogService;
    private final jakarta.validation.Validator validator;

    private final BillingLedger ledger;

    public BillingService(BillingLedger ledger, InvoiceRepository invoiceRepository,
                          InvoiceLineRepository invoiceLineRepository,
                          PaymentRepository paymentRepository,
                          PatientRepository patientRepository,
                          EncounterRepository encounterRepository,
                          ServiceItemRepository serviceItemRepository,
                          TariffRepository tariffRepository,
                          InsuranceCardRepository insuranceCardRepository,
                          AuditLogService auditLogService,
                          jakarta.validation.Validator validator) {
        this.ledger = ledger;
        this.validator = validator;
        this.invoiceRepository = invoiceRepository;
        this.invoiceLineRepository = invoiceLineRepository;
        this.paymentRepository = paymentRepository;
        this.patientRepository = patientRepository;
        this.encounterRepository = encounterRepository;
        this.serviceItemRepository = serviceItemRepository;
        this.tariffRepository = tariffRepository;
        this.insuranceCardRepository = insuranceCardRepository;
        this.auditLogService = auditLogService;
    }

    // ==================== TẠO HÓA ĐƠN ====================
    public InvoiceDetailResponse createInvoice(InvoiceCreateRequest req) {
        if (req == null || req.getPatientId() == null || req.getLines() == null || req.getLines().isEmpty()
                || req.getLines().stream().anyMatch(l -> l == null || l.getServiceItemId() == null
                        || l.getQuantity() == null || l.getQuantity() <= 0)) {
            throw new AppException(400, "Thiếu bệnh nhân hoặc dòng hóa đơn không hợp lệ.");
        }
        Encounter encounter = null;
        if (req.getEncounterId() != null) {
            encounter = lockVisit(req.getEncounterId());
            if (!encounter.getPatient().getId().equals(req.getPatientId())
                    || (req.getDiscount() != null && req.getDiscount().signum() != 0)) {
                throw new AppException(409, "Thông tin thu không khớp lượt khám.");
            }
            var expected = ledger.outstanding(encounter.getId());
            if (expected.size() != req.getLines().size() || !expected.stream().allMatch(x ->
                    req.getLines().stream().anyMatch(l -> x.getSourceType().equals(l.getSourceType())
                         && x.getSourceId().equals(l.getSourceId()) && x.getQuantity().equals(l.getQuantity())
                         && x.getServiceItemId().equals(l.getServiceItemId())))) {
                throw new AppException(409, "Hãy lập đủ và đúng các khoản chưa có hóa đơn.");
            }
        } else if (req.getLines().stream().anyMatch(l -> l.getSourceId()!=null || l.getSourceType()!=null)) {
            throw new AppException(400, "Dòng chi phí của lượt khám cần có mã lượt khám.");
        }
        return persistInvoice(req, encounter);
    }

    private Encounter lockVisit(Long id) {
        return encounterRepository.lockForBilling(id)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy lượt khám."));
    }

    private InvoiceDetailResponse persistInvoice(InvoiceCreateRequest req, Encounter encounter) {
        Patient patient = patientRepository.findById(req.getPatientId())
                .orElseThrow(() -> new AppException(404, "Không tìm thấy bệnh nhân."));
        Invoice invoice = new Invoice();
        invoice.setPatient(patient);
        invoice.setEncounter(encounter);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setStatus("DRAFT");

        invoice.setTotalAmount(BigDecimal.ZERO);
        invoice.setDiscount(req.getDiscount() != null ? req.getDiscount() : BigDecimal.ZERO);
        invoice.setNetAmount(BigDecimal.ZERO);
        invoice.setTotalInsuranceAmount(BigDecimal.ZERO);
        invoice.setTotalPatientAmount(BigDecimal.ZERO);
        invoice.setTotalPatientCopayAmount(BigDecimal.ZERO);
        invoice.setTotalExtraChargeAmount(BigDecimal.ZERO);


        Invoice savedInvoice = invoiceRepository.save(invoice);

        String payerType = (req.getPayerType() != null && !req.getPayerType().isBlank())
                ? req.getPayerType()
                : "CASH";

        if (!"CASH".equals(payerType) && !"INSURANCE".equals(payerType)) {
            throw new AppException(400, "Loại giá không hợp lệ.");
        }
        boolean isInsurance = "INSURANCE".equals(payerType);

        InsuranceCard insuranceCard = null;
        BigDecimal coverageRate = BigDecimal.ZERO; // ví dụ: 0.8 = 80%

        if (isInsurance) {
            insuranceCard = findActiveInsuranceCardForPatient(patient);
            if (insuranceCard == null) {
                throw new AppException(409, "Thẻ bảo hiểm không còn hiệu lực.");
            }
            // Nếu DB lưu 80.00 = 80% thì chia cho 100
            coverageRate = insuranceCard.getCoverageRate()
                    .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        }

        BigDecimal total = BigDecimal.ZERO;
        BigDecimal totalInsurance = BigDecimal.ZERO;
        BigDecimal totalPatient = BigDecimal.ZERO;
        BigDecimal totalCopay = BigDecimal.ZERO;
        BigDecimal totalExtra = BigDecimal.ZERO;

        if (req.getLines() != null) {
            for (InvoiceLineRequest lineReq : req.getLines()) {
                ServiceItem serviceItem = serviceItemRepository.findById(lineReq.getServiceItemId())
                        .orElseThrow(() -> new AppException(404, "Không tìm thấy dịch vụ."));

                BigDecimal qty = BigDecimal.valueOf(lineReq.getQuantity());

                BigDecimal unitPrice;           // giá dịch vụ (CASH) dùng để hiển thị
                BigDecimal lineAmount;          // tổng tiền theo giá dịch vụ

                BigDecimal insuranceAmount = BigDecimal.ZERO;    // BH chi trả
                BigDecimal patientAmount;                        // BN trả tổng
                BigDecimal insuranceBaseAmount = BigDecimal.ZERO; // tổng giá BH
                BigDecimal patientCopay = BigDecimal.ZERO;       // BN đồng chi trả trên giá BH
                BigDecimal extraCharge = BigDecimal.ZERO;        // phụ thu chênh lệch
                BigDecimal insuranceBaseUnitPrice = null;        // giá BH đơn vị

                if (isInsurance) {
                    // ===== Trường hợp có BHYT: mô hình 2 mức giá =====

                    // 1. Giá dịch vụ (CASH) – nếu không có thì fallback sang INSURANCE
                    BigDecimal priceService;
                    try {
                        priceService = findPriceFromTariff(serviceItem.getId(), "CASH");
                    } catch (AppException e) {
                        priceService = findPriceFromTariff(serviceItem.getId(), "INSURANCE");
                    }

                    // 2. Giá BHYT (INSURANCE) – nếu không có thì = giá dịch vụ
                    try {
                        insuranceBaseUnitPrice = findPriceFromTariff(serviceItem.getId(), "INSURANCE");
                    } catch (AppException e) {
                        insuranceBaseUnitPrice = priceService;
                    }

                    unitPrice = priceService;
                    lineAmount = unitPrice.multiply(qty);

                    // Tổng tiền theo giá BHYT
                    insuranceBaseAmount = insuranceBaseUnitPrice.multiply(qty);

                    // A. BHYT chi trả trên giá BHYT
                    insuranceAmount = insuranceBaseAmount
                            .multiply(coverageRate)
                            .setScale(2, RoundingMode.HALF_UP);

                    // B. BN đồng chi trả phần còn lại trên giá BHYT
                    patientCopay = insuranceBaseAmount.subtract(insuranceAmount);

                    // C. Phụ thu chênh lệch nếu giá dịch vụ > giá BHYT
                    if (lineAmount.compareTo(insuranceBaseAmount) > 0) {
                        extraCharge = lineAmount.subtract(insuranceBaseAmount);
                    }

                    // D. BN trả tổng = đồng chi trả + chênh lệch
                    patientAmount = patientCopay.add(extraCharge);

                } else {
                    // ===== Trường hợp không BHYT: BN trả full theo một loại tariff =====
                    unitPrice = findPriceFromTariff(serviceItem.getId(), payerType);
                    lineAmount = unitPrice.multiply(qty);
                    patientAmount = lineAmount;
                }

                // ===== Lưu xuống InvoiceLine =====
                InvoiceLine line = new InvoiceLine();
                line.setInvoice(savedInvoice);
                line.setServiceItem(serviceItem);
                line.setQuantity(lineReq.getQuantity());
                line.setUnitPrice(unitPrice);
                line.setLineAmount(lineAmount);
                line.setSourceType(lineReq.getSourceType());
                line.setSourceId(lineReq.getSourceId());

                if (isInsurance) {
                    line.setInsuranceBaseUnitPrice(insuranceBaseUnitPrice);
                    line.setInsuranceBaseAmount(insuranceBaseAmount);
                    line.setInsuranceAmount(insuranceAmount);
                    line.setPatientCopayAmount(patientCopay);
                    line.setExtraChargeAmount(extraCharge);
                    line.setPatientAmount(patientAmount);
                    line.setAppliedCoverageRate(coverageRate);
                    line.setInsuranceCard(insuranceCard);
                } else {
                    line.setInsuranceBaseUnitPrice(null);
                    line.setInsuranceBaseAmount(null);
                    line.setInsuranceAmount(BigDecimal.ZERO);
                    line.setPatientCopayAmount(null);
                    line.setExtraChargeAmount(null);
                    line.setPatientAmount(patientAmount);
                    line.setAppliedCoverageRate(null);
                    line.setInsuranceCard(null);
                }

                invoiceLineRepository.save(line);

                // ===== Cộng dồn lên Invoice =====
                total = total.add(lineAmount);
                totalInsurance = totalInsurance.add(insuranceAmount);
                totalPatient = totalPatient.add(patientAmount);
                if (patientCopay != null) totalCopay = totalCopay.add(patientCopay);
                if (extraCharge != null) totalExtra = totalExtra.add(extraCharge);
            }
        }

        savedInvoice.setTotalAmount(total);
        savedInvoice.setTotalInsuranceAmount(totalInsurance);
        savedInvoice.setTotalPatientAmount(totalPatient);
        savedInvoice.setTotalPatientCopayAmount(totalCopay);
        savedInvoice.setTotalExtraChargeAmount(totalExtra);

        BigDecimal discount = savedInvoice.getDiscount() != null
                ? savedInvoice.getDiscount()
                : BigDecimal.ZERO;

        BigDecimal net = totalPatient.subtract(discount);
        if (net.compareTo(BigDecimal.ZERO) < 0) {
            net = BigDecimal.ZERO;
        }
        savedInvoice.setNetAmount(net);
        if (net.signum() == 0) savedInvoice.setStatus("PAID");

        invoiceRepository.save(savedInvoice);

        return getInvoiceDetail(savedInvoice.getId());
    }

    // ==================== AUTO INVOICE THEO ENCOUNTER ====================
    public InvoiceDetailResponse createAutoInvoiceForEncounter(Long encounterId, AutoInvoiceRequest req) {

        if (req == null || Boolean.FALSE.equals(req.getIncludeConsult()) || Boolean.FALSE.equals(req.getIncludeDrugs())
                || Boolean.FALSE.equals(req.getIncludeLabs()) || Boolean.FALSE.equals(req.getIncludeImaging())) {
            throw new AppException(400, "Lập hóa đơn tập trung phải bao gồm toàn bộ chi phí.");
        }
        Encounter encounter = lockVisit(encounterId);
        var autoLines = ledger.outstanding(encounterId);
        Long patientId = encounter.getPatient().getId();
        String payerType = req.getPayerType();
        if (autoLines.isEmpty()) {
            throw new AppException(409, "Không còn dịch vụ cần lập hóa đơn.");
        }

        // Tính giá từ bảng giá đang hiệu lực.
        InvoiceCreateRequest createReq = new InvoiceCreateRequest();
        createReq.setPatientId(patientId);
        createReq.setEncounterId(encounterId);
        createReq.setPayerType(payerType);
        createReq.setDiscount(java.math.BigDecimal.ZERO);
        createReq.setLines(autoLines);

        return persistInvoice(createReq, encounter);
    }

    // ==================== LẤY CHI TIẾT HÓA ĐƠN ====================
    public InvoiceDetailResponse getInvoiceDetail(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy hóa đơn."));

        InvoiceDetailResponse dto = new InvoiceDetailResponse();
        dto.setId(invoice.getId());
        dto.setPatientId(invoice.getPatient().getId());
        dto.setPatientCode(invoice.getPatient().getPatientCode());
        dto.setPatientName(invoice.getPatient().getFullName());

        dto.setEncounterId(invoice.getEncounter() != null ? invoice.getEncounter().getId() : null);
        dto.setTotalAmount(invoice.getTotalAmount());
        dto.setDiscount(invoice.getDiscount());
        dto.setNetAmount(invoice.getNetAmount());
        dto.setStatus(invoice.getStatus());
        dto.setCreatedAt(invoice.getCreatedAt());
        dto.setTotalInsuranceAmount(invoice.getTotalInsuranceAmount());
        dto.setTotalPatientAmount(invoice.getTotalPatientAmount());
        dto.setTotalPatientCopayAmount(invoice.getTotalPatientCopayAmount());
        dto.setTotalExtraChargeAmount(invoice.getTotalExtraChargeAmount());

        // Lines
        List<InvoiceLine> lines = invoiceLineRepository.findByInvoice_Id(invoice.getId());
        List<InvoiceLineResponse> lineDtos = lines.stream()
                .map(this::mapInvoiceLineToResponse)
                .collect(Collectors.toList());
        dto.setLines(lineDtos);

        // Payments
        List<Payment> payments = paymentRepository.findByInvoice_Id(invoice.getId());
        List<PaymentResponse> paymentDtos = payments.stream()
                .map(this::mapPaymentToResponse)
                .collect(Collectors.toList());
        dto.setPayments(paymentDtos);

        return dto;
    }

    // ==================== DANH SÁCH HĐ THEO ENCOUNTER ====================
    public List<InvoiceDetailResponse> getInvoicesByEncounter(Long encounterId) {
        return invoiceRepository.findByEncounter_Id(encounterId).stream()
                .map(i -> getInvoiceDetail(i.getId()))
                .collect(Collectors.toList());
    }

    // ==================== THÊM THANH TOÁN ====================
    public InvoiceDetailResponse addPayment(Long invoiceId, PaymentCreateRequest req) {
        if (req == null) {
            throw new AppException(400, "Thiếu dữ liệu thanh toán.");
        }
        var violations = validator.validate(req);
        if (!violations.isEmpty()) {
            throw new AppException(400, violations.iterator().next().getMessage());
        }
        Invoice invoice = lockInvoice(invoiceId);
        if (invoice.getEncounter() != null) {
            String state = ledger.visit(invoice.getEncounter().getId()).paymentStatus();
            if (!"DRAFT".equals(state) && !"PARTIAL".equals(state)) {
                throw new AppException(409, "Kiểm tra các khoản chưa lập hóa đơn và đối soát lượt khám trước khi thu.");
            }
        }
        if (!"DRAFT".equals(invoice.getStatus()) && !"PARTIAL".equals(invoice.getStatus())) {
            throw new AppException(409, "Hóa đơn đã đóng hoặc không còn được phép thu tiền.");
        }

        String reference = req.getRefNumber().strip().toUpperCase(java.util.Locale.ROOT);
        if (paymentRepository.existsByRefNumber(reference)) {
            throw new AppException(409, "Mã giao dịch đã được ghi nhận. Vui lòng đối soát.");
        }
        List<Payment> previous = paymentRepository.findByInvoice_Id(invoiceId);
        BigDecimal paid = previous.stream().map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = invoice.getNetAmount().subtract(paid);
        if (remaining.signum() <= 0 || previous.stream().anyMatch(p -> p.getAmount().signum() <= 0)) {
            throw new AppException(409, "Hóa đơn không còn dư nợ hoặc cần đối soát.");
        }
        if (req.getAmount().compareTo(remaining) > 0) {
            throw new AppException(409, "Số tiền vượt quá số dư còn phải thu.");
        }

        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAmount(req.getAmount());
        payment.setMethod(req.getMethod());
        payment.setRefNumber(reference);
        payment.setPaidAt(LocalDateTime.now());
        // Unique index xử lý cả khi hai hóa đơn khác nhau dùng cùng mã.
        paymentRepository.saveAndFlush(payment);
        invoice.setStatus(req.getAmount().compareTo(remaining) == 0 ? "PAID" : "PARTIAL");
        return getInvoiceDetail(invoiceId);
    }

    private Invoice lockInvoice(Long invoiceId) {
        return invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy hóa đơn."));
    }

    // ==================== MAPPING HELPERS ====================
    private InvoiceLineResponse mapInvoiceLineToResponse(InvoiceLine line) {
        InvoiceLineResponse dto = new InvoiceLineResponse();
        dto.setId(line.getId());
        dto.setServiceItemId(line.getServiceItem().getId());
        dto.setServiceItemName(line.getServiceItem().getName());
        dto.setQuantity(line.getQuantity());
        dto.setUnitPrice(line.getUnitPrice());
        dto.setLineAmount(line.getLineAmount());
        dto.setSourceType(line.getSourceType());
        dto.setSourceId(line.getSourceId());
        dto.setInsuranceAmount(line.getInsuranceAmount());
        dto.setPatientAmount(line.getPatientAmount());
        dto.setAppliedCoverageRate(line.getAppliedCoverageRate());
        dto.setInsuranceCardId(
                line.getInsuranceCard() != null ? line.getInsuranceCard().getId() : null
        );

        // Các field mới cho nghiệp vụ 2 mức giá
        dto.setInsuranceBaseUnitPrice(line.getInsuranceBaseUnitPrice());
        dto.setPatientCopayAmount(line.getPatientCopayAmount());
        dto.setExtraChargeAmount(line.getExtraChargeAmount());

        return dto;
    }

    private PaymentResponse mapPaymentToResponse(Payment p) {
        PaymentResponse dto = new PaymentResponse();
        dto.setId(p.getId());
        dto.setAmount(p.getAmount());
        dto.setMethod(p.getMethod());
        dto.setPaidAt(p.getPaidAt());
        dto.setRefNumber(p.getRefNumber());
        return dto;
    }

    // ==================== TÌM GIÁ TARIFF ====================
    private BigDecimal findPriceFromTariff(Long serviceItemId, String payerType) {
        LocalDate today = LocalDate.now();

        List<Tariff> tariffs = tariffRepository.findActiveTariffs(serviceItemId, payerType, today);
        if (tariffs.isEmpty()) {
            throw new AppException(409, "Chưa có bảng giá áp dụng cho dịch vụ.");
        }

        // đơn giản lấy tariff đầu tiên
        return tariffs.get(0).getPrice();
    }

    // ==================== TÌM THẺ BHYT CÓ HIỆU LỰC ====================
    private InsuranceCard findActiveInsuranceCardForPatient(Patient patient) {
        List<InsuranceCard> cards = insuranceCardRepository.findByPatient_Id(patient.getId());
        if (cards == null || cards.isEmpty()) {
            return null;
        }

        LocalDate today = LocalDate.now();

        // Ưu tiên thẻ primary & còn hạn
        return cards.stream()
                .filter(c ->
                        (c.getValidFrom() == null || !c.getValidFrom().isAfter(today)) &&
                                (c.getValidTo() == null || !c.getValidTo().isBefore(today)))
                .sorted((c1, c2) -> {
                    // primary trước, sau đó ưu tiên valid_to muộn hơn
                    int p1 = Boolean.TRUE.equals(c1.getPrimary()) ? 0 : 1;
                    int p2 = Boolean.TRUE.equals(c2.getPrimary()) ? 0 : 1;
                    int cmp = Integer.compare(p1, p2);
                    if (cmp != 0) return cmp;
                    LocalDate v1 = c1.getValidTo();
                    LocalDate v2 = c2.getValidTo();
                    if (v1 == null && v2 == null) return 0;
                    if (v1 == null) return 1;
                    if (v2 == null) return -1;
                    return v2.compareTo(v1); // valid_to xa hơn lên trước
                })
                .findFirst()
                .orElse(null);
    }

    // ==================== BILLING PREVIEW ====================
    public BillingPreviewResponse getBillingPreview(Long encounterId) {

        Encounter encounter = encounterRepository.findById(encounterId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy lượt khám."));

        if (encounter.getPatient() == null) {
            throw new AppException(409, "Lượt khám chưa có bệnh nhân.");
        }

        BillingPreviewResponse res = new BillingPreviewResponse();
        res.setEncounterId(encounter.getId());
        res.setPatientId(encounter.getPatient().getId());
        res.setPatientCode(encounter.getPatient().getPatientCode());
        res.setPatientName(encounter.getPatient().getFullName());

        res.setServices(ledger.preview(encounterId));
        return res;
    }

    // Giữ bản nháp đã hủy để đối soát.
    public void deleteInvoice(Long invoiceId) {
        Invoice invoice = lockInvoice(invoiceId);
        if (!"DRAFT".equals(invoice.getStatus()) || paymentRepository.existsByInvoice_Id(invoiceId)) {
            throw new AppException(409, "Chỉ có thể xóa hóa đơn nháp chưa thu tiền.");
        }
        invoice.setStatus("CANCELLED");
        auditLogService.log(
                "CANCEL",
                "Invoice",
                invoiceId,
                "Hủy hóa đơn nháp. Tổng tiền: " + invoice.getTotalAmount()
        );
        invoiceRepository.save(invoice);
    }
}
