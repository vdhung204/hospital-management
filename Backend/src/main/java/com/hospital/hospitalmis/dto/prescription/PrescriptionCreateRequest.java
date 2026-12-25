package com.hospital.hospitalmis.dto.prescription;

import java.util.List;

public class PrescriptionCreateRequest {

    private List<PrescriptionItemRequest> items;

    public List<PrescriptionItemRequest> getItems() { return items; }
    public void setItems(List<PrescriptionItemRequest> items) { this.items = items; }
}
