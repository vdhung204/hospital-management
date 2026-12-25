package com.hospital.hospitalmis.dto.pharmacy;

import java.util.List;

public class DispenseCreateRequest {

    private Long prescriptionId;

    private List<DispenseItemCreateRequest> items;

    public Long getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(Long prescriptionId) { this.prescriptionId = prescriptionId; }

    public List<DispenseItemCreateRequest> getItems() { return items; }
    public void setItems(List<DispenseItemCreateRequest> items) { this.items = items; }
}
