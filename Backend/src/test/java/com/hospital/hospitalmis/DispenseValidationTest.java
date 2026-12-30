package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.pharmacy.*;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.service.StaffAccessService;
import com.hospital.hospitalmis.service.impl.DispenseServiceImpl;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DispenseValidationTest {
    final DispenseRepository tickets = mock(DispenseRepository.class);
    final DispenseItemRepository details = mock(DispenseItemRepository.class);
    final StockTransactionRepository stock = mock(StockTransactionRepository.class);
    final PrescriptionRepository prescriptions = mock(PrescriptionRepository.class);
    final DrugBatchRepository batches = mock(DrugBatchRepository.class);
    final StaffAccessService access = mock(StaffAccessService.class);
    final DispenseServiceImpl service = new DispenseServiceImpl(tickets, details, stock, prescriptions, batches, access, mock(com.hospital.hospitalmis.service.BillingLedger.class));
    final Prescription rx = new Prescription();
    final DispenseCreateRequest request = new DispenseCreateRequest();
    final Drug drug = new Drug();
    final DrugBatch first = new DrugBatch();
    final DrugBatch second = new DrugBatch();

    DispenseItemCreateRequest item(long id, int quantity) {
        var line = new DispenseItemCreateRequest();
        line.setDrugBatchId(id);
        line.setQuantity(quantity);
        return line;
    }

    @BeforeEach void setup() {
        drug.setId(1L);
        rx.setId(201L);
        rx.setStatus("ACTIVE");
        rx.setEncounter(new Encounter());
        rx.getEncounter().setId(301L);
        rx.getEncounter().setStatus("COMPLETED");
        PrescriptionItem line = new PrescriptionItem();
        line.setDrug(drug);
        line.setQuantity(10);
        rx.addItem(line);
        first.setId(101L);
        second.setId(102L);
        for (var batch : List.of(first, second)) {
            batch.setDrug(drug);
            batch.setExpiryDate(LocalDate.now().plusDays(10));
            batch.setQuantityOnHand(20);
            when(batches.findByIdForUpdate(batch.getId())).thenReturn(Optional.of(batch));
        }
        request.setPrescriptionId(201L);
        request.setItems(List.of(item(101L, 6), item(102L, 4)));
        when(access.getCurrentPharmacist()).thenReturn(new Staff());
        when(prescriptions.findByIdForUpdate(201L)).thenReturn(Optional.of(rx));
        when(tickets.save(any(Dispense.class))).thenAnswer(i -> {
            Dispense saved = i.getArgument(0);
            saved.setId(71L);
            return saved;
        });
        when(details.save(any(DispenseItem.class))).thenAnswer(i -> i.getArgument(0));
    }

    void reject(int code) {
        AppException error = assertThrows(AppException.class, () -> service.createDispense(request));
        assertEquals(code, error.getErrorCode());
        verify(tickets, never()).save(any());
        verify(batches, never()).save(any());
        verify(prescriptions, never()).save(any());
        verifyNoInteractions(stock, details);
        assertEquals(20, first.getQuantityOnHand());
    }

    @Test void splitAcrossTwoBatches() {
        var result = service.createDispense(request);
        assertEquals(2, result.getItems().size());
        assertEquals(14, first.getQuantityOnHand());
        assertEquals(16, second.getQuantityOnHand());
        assertEquals("DONE", rx.getStatus());
        verify(stock).save(argThat(t -> t.getQuantity() == -6 && t.getDrugBatch() == first));
        verify(stock).save(argThat(t -> t.getQuantity() == -4 && t.getDrugBatch() == second));
    }

    @Test void locksPrescriptionBeforeBatchesInAscendingOrder() {
        request.setItems(List.of(item(102,4), item(101,6)));
        service.createDispense(request);
        var order = inOrder(prescriptions, batches);
        order.verify(prescriptions).findByIdForUpdate(201L);
        order.verify(batches).findByIdForUpdate(101L);
        order.verify(batches).findByIdForUpdate(102L);
        order.verify(batches, times(2)).save(any(DrugBatch.class));
    }

    @Test void duplicateBatch() { request.setItems(List.of(item(101,6),item(101,4))); reject(400); }
    @Test void zeroQuantity() { request.setItems(List.of(item(101,0))); reject(400); }
    @Test void nullItem() { request.setItems(Collections.singletonList(null)); reject(400); }
    @Test void missingPrescription() { request.setPrescriptionId(999L); reject(404); }
    @Test void emptyPrescription() { rx.getItems().clear(); reject(409); }
    @Test void deletedVisit() { rx.getEncounter().setIsDeleted(true); reject(404); }
    @Test void missingVisit() { rx.setEncounter(null); reject(404); }
    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"WAITING", "IN_PROGRESS"})
    void incompleteVisit(String status) {
        rx.getEncounter().setStatus(status);
        reject(409);
        verifyNoInteractions(batches);
        assertEquals("ACTIVE", rx.getStatus());
    }
    @ParameterizedTest @ValueSource(strings = {"CANCELLED","DONE"})
    void inactivePrescription(String status) { rx.setStatus(status); reject(409); }
    @Test void previousDispense() {
        var ticket = new Dispense();
        ticket.setStatus("COMPLETED");
        when(tickets.findByPrescriptionId(201L)).thenReturn(List.of(ticket));
        reject(409);
    }
    @Test void missingBatch() { request.setItems(List.of(item(999,10))); reject(404); }
    @Test void deletedBatch() { second.setIsDeleted(true); reject(404); }
    @Test void missingDrug() { second.setDrug(null); reject(409); }
    @Test void deletedDrug() { drug.setIsDeleted(true); reject(409); }
    @Test void noExpiry() { second.setExpiryDate(null); reject(409); }
    @Test void expired() { second.setExpiryDate(LocalDate.now().minusDays(1)); reject(409); }
    @Test void stockTooLow() { second.setQuantityOnHand(3); reject(409); }
    @Test void wrongDrugSameTotal() {
        Drug other = new Drug();
        other.setId(2L);
        second.setDrug(other);
        reject(409);
    }
    @ParameterizedTest @ValueSource(ints = {3,5})
    void wrongTotal(int secondQty) {
        request.setItems(List.of(item(101,6), item(102,secondQty)));
        reject(409);
    }
}
