package com.hospital.hospitalmis;

import com.hospital.hospitalmis.controller.EncounterController;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.exception.GlobalExceptionHandler;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.CustomUserDetails;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.*;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EncounterMvcTest {
    @Configuration
    @EnableMethodSecurity
    static class MethodSecurity {}

    private static final String API = "/api/encounters";
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final EncounterRepository encounters = mock(EncounterRepository.class);
    private final EncounterDiagnosisRepository diagnoses = mock(EncounterDiagnosisRepository.class);
    private final AtomicReference<Encounter> current = new AtomicReference<>();
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var patients = mock(PatientRepository.class);
        var departments = mock(DepartmentRepository.class);
        var staff = mock(StaffRepository.class);
        var codes = mock(ICD10CodeRepository.class);
        var auth = new SecurityUtils();
        var access = new EncounterAccessService(auth, staff, encounters);
        var service = new EncounterService(encounters,
                new com.hospital.hospitalmis.service.ReceptionService(mock(AppointmentRepository.class),
                        encounters, patients, staff, departments), diagnoses,
                mock(ClinicalNoteRepository.class), codes,
                mock(AuditLogService.class), access, auth);
        context.register(MethodSecurity.class);
        context.registerBean(EncounterController.class,
                () -> new EncounterController(service, mock(EncounterDetailService.class)));
        context.refresh();
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(EncounterController.class))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        Patient patient = new Patient();
        patient.setId(1L);
        Department department = new Department();
        department.setId(2L);
        Staff doctor = new Staff();
        doctor.setId(5L);
        doctor.setDepartment(department);
        when(staff.lockActiveDoctor(5L)).thenReturn(Optional.of(doctor));
        doctor.setStaffType("DOCTOR");
        doctor.setIsDeleted(false);
        ICD10Code code = new ICD10Code();
        code.setCode("TEST");
        when(patients.lockActivePatient(1L)).thenReturn(Optional.of(patient));
        when(departments.lockActiveDepartment(2L)).thenReturn(Optional.of(department));
        when(staff.findByUser_Id(10L)).thenReturn(Optional.of(doctor));
        when(codes.findById("TEST")).thenReturn(Optional.of(code));
        when(encounters.save(any(Encounter.class))).thenAnswer(invocation -> {
            Encounter row = invocation.getArgument(0);
            row.setId(101L);
            current.set(row);
            return row;
        });
        when(encounters.findByIdAndDoctorIdAndIsDeletedFalse(101L, 5L))
                .thenAnswer(i -> Optional.ofNullable(current.get()).filter(e -> e.getDoctorId().equals(5L)));
        when(diagnoses.save(any(EncounterDiagnosis.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void login(String role) {
        var principal = mock(CustomUserDetails.class);
        when(principal.getUserId()).thenReturn(10L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    void receptionToCompletion() throws Exception {
        login("RECEPTIONIST");
        mvc.perform(post(API).contentType(APPLICATION_JSON).content("""
                {"patientId":1,"departmentId":2,"doctorId":5,"encounterType":"OUTPATIENT"}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.id").value(101));

        String visit = API + "/101";
        mvc.perform(put(visit + "/status").param("status", "IN_PROGRESS")).andExpect(status().isForbidden());
        login("DOCTOR");
        mvc.perform(put(visit + "/status").param("status", "COMPLETED")).andExpect(status().isConflict());
        mvc.perform(put(visit + "/status").param("status", "IN_PROGRESS")).andExpect(status().isOk());
        String diagnosis = """
                {"icd10Code":"TEST","primary":true}
                """;
        mvc.perform(post(visit + "/diagnoses").contentType(APPLICATION_JSON).content(diagnosis))
                .andExpect(status().isOk()).andExpect(jsonPath("$.icd10Code").value("TEST"))
                .andExpect(jsonPath("$.primary").value(true));
        mvc.perform(put(visit + "/status").param("status", "COMPLETED")).andExpect(status().isOk());
        mvc.perform(get(visit)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(post(visit + "/diagnoses").contentType(APPLICATION_JSON).content(diagnosis))
                .andExpect(status().isConflict());
        verify(diagnoses, times(1)).save(any(EncounterDiagnosis.class));
    }

    @Test
    void patientCannotCreateEncounter() throws Exception {
        login("PATIENT");
        mvc.perform(post(API).contentType(APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        verify(encounters, never()).save(any(Encounter.class));
    }
}
