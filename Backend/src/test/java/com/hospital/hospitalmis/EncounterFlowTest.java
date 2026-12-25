package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.ClinicalNoteCreateRequest;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.enums.EncounterStatus;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.*;
import java.util.Optional;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.function.Executable;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EncounterFlowTest {
    final SecurityUtils auth = mock(SecurityUtils.class);
    final StaffRepository staffRepo = mock(StaffRepository.class);
    final EncounterRepository repo = mock(EncounterRepository.class);
    final ClinicalNoteRepository notes = mock(ClinicalNoteRepository.class);
    final AuditLogService audit = mock(AuditLogService.class);
    final EncounterAccessService access = new EncounterAccessService(auth, staffRepo, repo);
    final EncounterService service = new EncounterService(repo, null, null, null, notes,
            null, null, audit, access, auth);
    final Staff doctor = new Staff();
    final Encounter enc = new Encounter();

    @BeforeEach void prepare() {
        when(auth.hasRole("DOCTOR")).thenReturn(true);
        when(auth.getCurrentUserId()).thenReturn(10L);
        doctor.setId(5L);
        doctor.setIsDeleted(false);
        doctor.setStaffType("DOCTOR");
        when(staffRepo.findByUser_Id(10L)).thenReturn(Optional.of(doctor));
        enc.setId(101L);
        enc.setDoctorId(5L);
        enc.setStatus("WAITING");
        when(repo.findByIdAndDoctorIdAndIsDeletedFalse(101L, 5L)).thenReturn(Optional.of(enc));
    }

    void expectCode(int code, Executable call) {
        assertEquals(code, assertThrows(AppException.class, call).getErrorCode());
    }

    @Test void activeDoctor() { assertEquals(5L, access.getCurrentDoctorId()); }
    @Test void deletedStaff() { doctor.setIsDeleted(true); expectCode(403, access::getCurrentDoctorId); }
    @Test void wrongType() { doctor.setStaffType("TECH"); expectCode(403, access::getCurrentDoctorId); }
    @Test void notDoctor() { when(auth.hasRole("DOCTOR")).thenReturn(false); expectCode(403, access::getCurrentDoctorId); }
    @Test void unassigned() { expectCode(404, () -> access.getAssignedEncounter(102L)); }
    @Test void queue() { service.getDoctorQueue(); verify(repo).findDoctorQueue(eq(5L), any(), any()); }
    @Test void readCompleted() { enc.setStatus("COMPLETED"); assertSame(enc, access.getAssignedEncounter(101L)); }
    @Test void readCompletedSummary() { enc.setStatus("COMPLETED"); service.getEncounter(101L); }
    @Test void waitingNote() { expectCode(409, () -> service.addNote(101L, new ClinicalNoteCreateRequest())); }
    @Test void completedVitals() { enc.setStatus("COMPLETED"); expectCode(409, () -> service.updateVitals(101L, null)); }
    @Test void completedDiagnosis() { enc.setStatus("COMPLETED"); expectCode(409, () -> service.addDiagnosis(101L, null)); }
    @Test void author() {
        enc.setStatus("IN_PROGRESS");
        when(notes.save(any(ClinicalNote.class))).thenAnswer(i -> i.getArgument(0));
        assertEquals(10L, service.addNote(101L, new ClinicalNoteCreateRequest()).getCreatedBy());
    }
    @Test void start() { service.updateStatus(101L, "IN_PROGRESS"); assertEquals("IN_PROGRESS",enc.getStatus()); verify(repo).save(enc); }
    @Test void finish() { enc.setStatus("IN_PROGRESS"); service.updateStatus(101L,"COMPLETED"); assertEquals("COMPLETED",enc.getStatus()); }
    @Test void skip() { expectCode(409, () -> service.updateStatus(101L,"COMPLETED")); }
    @Test void repeat() { enc.setStatus("IN_PROGRESS"); service.updateStatus(101L,"IN_PROGRESS"); verify(repo, never()).save(any()); verifyNoInteractions(audit); }
    @Test void invalid() { expectCode(400, () -> EncounterStatus.fromString("X")); }
    @Test void nullInput() { expectCode(400, () -> EncounterStatus.fromString(null)); }
    @Test void normalized() { service.updateStatus(101L, " in_progress "); assertEquals("IN_PROGRESS",enc.getStatus()); }
}
