package com.hospital.hospitalmis.controller;

import com.hospital.hospitalmis.dto.inventory.StockImportRequest;

import com.hospital.hospitalmis.service.InventoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inventory")
@PreAuthorize("hasAnyRole('ADMIN','PHARMACIST')")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    // API: Tạo phiếu nhập kho
    // POST /api/inventory/import
    @PostMapping("/import")
    public ResponseEntity<String> importStock(@RequestBody StockImportRequest request) {
        inventoryService.createImport(request);
        return ResponseEntity.ok("Nhập kho thành công!");
    }
}
