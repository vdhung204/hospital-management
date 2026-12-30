package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.dto.inventory.StockImportRequest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import com.hospital.hospitalmis.dto.exception.AppException;

import java.time.LocalDate;

@Service
@Transactional
public class InventoryService {
    private final DrugBatchRepository drugBatchRepository;
    private final DrugRepository drugRepository;
    private final StockTransactionRepository stockTransactionRepository;

    public InventoryService(DrugBatchRepository drugBatchRepository,
            StockTransactionRepository stockTransactionRepository,
            DrugRepository drugRepository) {
        this.drugBatchRepository = drugBatchRepository;
        this.stockTransactionRepository = stockTransactionRepository;
        this.drugRepository = drugRepository;
    }

    public void createImport(StockImportRequest req) {

        validateImportRequest(req);

        String batchNumber = req.getBatchNumber().trim();

        Drug drug = drugRepository.findActiveByIdForUpdate(req.getDrugId())
                .orElseThrow(() -> new AppException(404, "Không tìm thấy thuốc tương ứng"));

        List<DrugBatch> existingBatches = drugBatchRepository
                .findByDrugIdAndBatchNumberForUpdate(drug.getId(), batchNumber);

        if (existingBatches.size() > 1) {
            throw new AppException(409, "Có nhiều bản ghi trùng số lô. Vui lòng kiểm tra lại!");
        }

        DrugBatch batch;
        if (existingBatches.isEmpty()) {
            // TRƯỜNG HỢP 1: Lô này hoàn toàn mới -> Tạo mới (Happy Case)
            batch = new DrugBatch();
            batch.setDrug(drug);
            batch.setBatchNumber(batchNumber);
            batch.setExpiryDate(req.getExpiryDate());
            batch.setQuantityOnHand(req.getQuantity());
            batch.setIsDeleted(false);
        } else {
            // Lô đã tồn tại, kiểm tra Hạn Sử Dụng
            // Giả sử logic là: 1 số lô chỉ được phép có 1 hạn dùng duy nhất
            batch = existingBatches.get(0);

            if (!Boolean.FALSE.equals(batch.getIsDeleted())) {

                throw new AppException(
                        409,
                        "Lô thuốc đã bị vô hiệu hóa!");
            }

            if (!req.getExpiryDate().equals(batch.getExpiryDate())) {

                throw new AppException(
                        409,
                        "Hạn sử dụng không khớp với lô thuốc hiện tại!");
            }

            if (batch.getQuantityOnHand() == null
                    || batch.getQuantityOnHand() < 0) {

                throw new AppException(
                        409,
                        "Dữ liệu tồn kho hiện tại không hợp lệ!");
            }

            // 7. Cộng tồn kho
            long newQuantity = (long) batch.getQuantityOnHand()
                    + req.getQuantity();

            if (newQuantity > Integer.MAX_VALUE) {

                throw new AppException(
                        409,
                        "Số lượng tồn kho vượt giới hạn!");
            }

            batch.setQuantityOnHand((int) newQuantity);
        }

        // 3. Lưu và ghi log
        DrugBatch savedBatch = drugBatchRepository.save(batch);

        StockTransaction tx = new StockTransaction();
        tx.setDrugBatch(savedBatch);
        tx.setTxnType("IN");
        tx.setQuantity(req.getQuantity());
        tx.setTxnTime(LocalDateTime.now());
        tx.setReferenceType("IMPORT");
        tx.setDetails(req.getNote());

        stockTransactionRepository.save(tx);
    }

    private void validateImportRequest(StockImportRequest req) {
        if (req == null) {
            throw new AppException(
                    400,
                    "Dữ liệu nhập kho không hợp lệ!");
        }
        if (req.getDrugId() == null || req.getDrugId() <= 0) {
            throw new AppException(
                    400,
                    "Mã thuốc không hợp lệ!");
        }
        if (req.getBatchNumber() == null
                || req.getBatchNumber().isBlank()) {

            throw new AppException(
                    400,
                    "Số lô thuốc không được để trống!");
        }

        if (req.getBatchNumber().trim().length() > 50) {
            throw new AppException(
                    400,
                    "Số lô thuốc không được vượt quá 50 ký tự!");
        }

        if (req.getExpiryDate() == null) {
            throw new AppException(
                    400,
                    "Hạn sử dụng không được để trống!");
        }

        if (req.getExpiryDate().isBefore(LocalDate.now())) {
            throw new AppException(
                    400,
                    "Không thể nhập lô thuốc đã hết hạn!");
        }

        if (req.getQuantity() == null || req.getQuantity() <= 0) {
            throw new AppException(
                    400,
                    "Số lượng nhập phải lớn hơn 0!");
        }
    }
}
