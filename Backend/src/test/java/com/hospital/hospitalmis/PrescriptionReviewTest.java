package com.hospital.hospitalmis;

import com.hospital.hospitalmis.controller.PrescriptionController;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.prescription.*;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.*;
import com.hospital.hospitalmis.service.*;
import com.hospital.hospitalmis.service.impl.PrescriptionServiceImpl;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PrescriptionReviewTest {
    @Mock PrescriptionRepository prescriptions;
    @Mock PrescriptionItemRepository items;
    @Mock EncounterRepository encounters;
    @Mock DrugRepository drugs;
    @Mock StaffRepository staff;
    final SecurityUtils auth = new SecurityUtils();
    final Encounter visit = new Encounter();
    final Prescription rx = new Prescription();
    final PrescriptionCreateRequest request = new PrescriptionCreateRequest();
    final PrescriptionItemRequest line = new PrescriptionItemRequest();
    PrescriptionService service;

    void login(String role) {
        CustomUserDetails principal = mock(CustomUserDetails.class);
        lenient().when(principal.getUserId()).thenReturn(10L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @BeforeEach void setup() {
        login("DOCTOR");
        Staff doctor = new Staff();
        doctor.setId(5L);
        doctor.setStaffType("DOCTOR");
        doctor.setIsDeleted(false);
        visit.setId(11L);
        visit.setDoctorId(5L);
        visit.setStatus("IN_PROGRESS");
        visit.setIsDeleted(false);
        rx.setId(22L);
        rx.setStatus("ACTIVE");
        rx.setEncounter(visit);
        rx.setPrescriber(doctor);
        Drug drug = new Drug();
        drug.setId(33L);
        line.setDrugId(33L);
        line.setQuantity(2);
        request.setItems(List.of(line));
        lenient().when(staff.findByUser_Id(10L)).thenReturn(Optional.of(doctor));
        lenient().when(staff.findByIdAndIsDeletedFalse(5L)).thenReturn(Optional.of(doctor));
        lenient().when(encounters.findByIdAndDoctorIdAndIsDeletedFalse(11L, 5L))
                .thenAnswer(i -> Optional.of(visit).filter(e -> Long.valueOf(5).equals(e.getDoctorId())
                        && Boolean.FALSE.equals(e.getIsDeleted())));
        lenient().when(prescriptions.findById(22L)).thenReturn(Optional.of(rx));
        lenient().when(prescriptions.findByIdForUpdate(22L)).thenReturn(Optional.of(rx));
        lenient().when(prescriptions.findByEncounterIdForUpdate(11L)).thenReturn(List.of(rx));
        lenient().when(prescriptions.findByEncounter_Id(11L)).thenReturn(List.of(rx));
        lenient().when(prescriptions.save(any(Prescription.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(drugs.findByIdAndIsDeletedFalse(33L)).thenReturn(Optional.of(drug));
        lenient().when(drugs.findById(33L)).thenReturn(Optional.of(drug));
        service = new PrescriptionServiceImpl(new EncounterAccessService(auth, staff, encounters),
                prescriptions, items, encounters, staff, drugs, auth, mock(com.hospital.hospitalmis.service.BillingLedger.class));
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    void expect(int code, Executable action) {
        assertEquals(code, assertThrows(AppException.class, action).getErrorCode());
    }

    @Test void readOwn() { assertEquals(22L, service.getById(22L).getId()); }
    @Test void pharmacistRead() { login("PHARMACIST"); assertEquals(22L, service.getById(22L).getId()); }
    @Test void missingRead() { expect(404, () -> service.getById(99L)); }
    @Test void missingCancel() { expect(404, () -> service.cancelPrescription(99L)); }
    @Test void foreignRead() { visit.setDoctorId(6L); expect(404, () -> service.getById(22L)); }
    @Test void foreignList() { visit.setDoctorId(6L); expect(404, () -> service.getByEncounter(11L)); }
    @Test void deletedRead() { visit.setIsDeleted(true); expect(404, () -> service.getById(22L)); }
    @Test void waitingCancel() { visit.setStatus("WAITING"); expect(409, () -> service.cancelPrescription(22L)); }
    @Test void deletedCancel() { visit.setIsDeleted(true); expect(404, () -> service.cancelPrescription(22L)); }
    @Test void doneCancel() { rx.setStatus("DONE"); expect(409, () -> service.cancelPrescription(22L)); }
    @Test void cancelledUpdate() { rx.setStatus("CANCELLED"); expect(409, () -> service.createPrescription(11L, request)); }
    @Test void completedUpdate() { visit.setStatus("COMPLETED"); expect(409, () -> service.createPrescription(11L, request)); }
    @Test void noItems() { request.setItems(null); expect(400, () -> service.createPrescription(11L, request)); }
    @Test void emptyItems() { request.setItems(List.of()); expect(400, () -> service.createPrescription(11L, request)); }
    @Test void nullLine() { request.setItems(Collections.singletonList(null)); expect(400, () -> service.createPrescription(11L, request)); }
    @Test void zeroQty() { line.setQuantity(0); expect(400, () -> service.createPrescription(11L, request)); }
    @Test void updateResponse() { assertEquals(1, service.createPrescription(11L, request).getItems().size()); }
    @Test void createResponse() {
        when(prescriptions.findByEncounterIdForUpdate(11L)).thenReturn(List.of());
        var result = service.createPrescription(11L, request);
        assertEquals(5L, result.getPrescriberId());
        assertEquals(1, result.getItems().size());
    }

    @Configuration
    @EnableMethodSecurity
    static class Security {}
    void withController(java.util.function.Consumer<PrescriptionController> test) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Security.class);
            context.registerBean(PrescriptionController.class, () -> new PrescriptionController(service));
            context.refresh();
            test.accept(context.getBean(PrescriptionController.class));
        }
    }

    @Test void doctorCancelEndpoint() {
        withController(c -> assertEquals("CANCELLED", c.cancel(22L).getBody().getStatus()));
    }
    @Test void doctorPendingDenied() {
        withController(c -> assertThrows(AccessDeniedException.class, c::getPending));
    }
    @Test void patientCreateDenied() {
        login("PATIENT");
        withController(c -> assertThrows(AccessDeniedException.class, () -> c.create(11L, request)));
    }

    private EncounterDetailService portal(Long patientId) {
        login("PATIENT");
        var principal = (CustomUserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        lenient().when(principal.getPatientId()).thenReturn(patientId);
        lenient().when(encounters.findByIdAndPatient_IdAndIsDeletedFalse(11L, 7L))
                .thenAnswer(i -> Optional.of(visit).filter(e -> Boolean.FALSE.equals(e.getIsDeleted())));
        return new EncounterDetailService(encounters, mock(ClinicalNoteRepository.class),
                mock(EncounterDiagnosisRepository.class), mock(ClinicalOrderRepository.class),
                mock(ClinicalOrderItemRepository.class), mock(LabResultRepository.class),
                mock(ImagingResultRepository.class), mock(ServiceItemRepository.class),
                mock(LabTestRepository.class), mock(ImagingProcedureRepository.class),
                service, mock(BillingService.class), staff, new EncounterAccessService(auth, staff, encounters));
    }

    @Test void patientOwnPortal() {
        var detail = portal(7L).getEncounterDetailForPatient(11L);
        assertEquals(22L, detail.getPrescriptions().getFirst().getId());
    }
    @Test void patientForeignPortal() {
        var detail = portal(8L);
        expect(404, () -> detail.getEncounterDetailForPatient(11L));
        verify(prescriptions, never()).findByEncounter_Id(anyLong());
    }
    @Test void patientDeletedPortal() {
        visit.setIsDeleted(true);
        var detail = portal(7L);
        expect(404, () -> detail.getEncounterDetailForPatient(11L));
    }
    @Test void patientForeignService() {
        portal(8L);
        expect(404, () -> service.getByEncounter(11L));
        verify(prescriptions, never()).findByEncounter_Id(anyLong());
    }
    @Test void patientMissingProfile() {
        portal(null);
        expect(403, () -> service.getByEncounter(11L));
    }
    @Test void patientStaffEndpointDenied() {
        portal(7L);
        withController(c -> assertThrows(AccessDeniedException.class, () -> c.getByEncounter(11L)));
    }
    @Test void receptionistReadDenied() {
        login("RECEPTIONIST");
        expect(403, () -> service.getByEncounter(11L));
        verify(prescriptions, never()).findByEncounter_Id(anyLong());
    }
}
