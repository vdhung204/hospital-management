package com.hospital.hospitalmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named="HM16_PORT", matches="[0-9]{4,5}")
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm26_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root","spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=none"
})
@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReceptionIT {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    String desk, patient;
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    String tomorrow = today.plusDays(1).toString();
    static final String API="/api/appointments";

    @BeforeAll void start() throws Exception {
        assertEquals("hm26_test",db.queryForObject("select database()",String.class));
        desk = login("demo_desk");
        patient = login("demo_patient");
    }

    String login(String name) throws Exception {
        String result = mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("username",name,"password","Demo-Only-Hospital-27"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer "+json.readTree(result).get("accessToken").asText();
    }

    @BeforeEach void reset() {
        db.update("delete from encounter");
        db.update("delete from appointment");
    }

    int send(String path, String token, Object body) throws Exception {
        return mvc.perform(post(path).header("Authorization",token).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(body))).andReturn().getResponse().getStatus();
    }

    Map<String,Object> booking(int who,int doctor,String dateTime) {
        return Map.of("departmentId",1,"patientId",who,"doctorId",doctor,"scheduledAt",dateTime);
    }

    void seed(int id,int who,int doctor) {
        db.update("insert into appointment(id,patient_id,department_id,doctor_id,scheduled_at,status) values(?,?,1,?,?,'SCHEDULED')",
                id,who,doctor,today.atTime(8,0));
    }

    int count(String sql) { return db.queryForObject(sql,Integer.class); }

    List<Integer> race(Callable<Integer> a, Callable<Integer> b) throws Exception {
        CyclicBarrier gate = new CyclicBarrier(2);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var x=pool.submit(() -> {gate.await(5,TimeUnit.SECONDS);return a.call();});
            var y=pool.submit(() -> {gate.await(5,TimeUnit.SECONDS);return b.call();});
            return List.of(x.get(12,TimeUnit.SECONDS),y.get(12,TimeUnit.SECONDS)).stream().sorted().toList();
        }
    }

    @Test void slotsAndInvalidTime() throws Exception {
        mvc.perform(get(API+"/doctors/3/slots?date="+tomorrow).header("Authorization",patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(16))
                .andExpect(jsonPath("$[0]").value("08:00")).andExpect(jsonPath("$[15]").value("16:30"));
        for(String hour:List.of("07:30","08:10","12:00","12:30","17:00","08:00:01")) {
            assertEquals(400,send(API,desk,booking(1,3,tomorrow+"T"+hour)));
        }
        assertEquals(400,send(API,desk,booking(1,3,today.minusDays(1)+"T09:00")));
        assertEquals(0,count("select count(*) from appointment"));
    }

    @Test void requireDoctorAndDepartment() throws Exception {
        String at=tomorrow+"T08:00";
        assertEquals(400,send(API,desk,Map.of("doctorId",3,"patientId",1,"scheduledAt",at)));
        assertEquals(400,send(API,desk,Map.of("departmentId",1,"patientId",1,"scheduledAt",at)));
        assertEquals(400,send(API,desk,Map.of("departmentId",2,"doctorId",3,"patientId",1,"scheduledAt",at)));
        assertEquals(404,send(API,desk,booking(1,2,at)));
        db.update("update staff set is_active=0 where id=3");
        try { assertEquals(404,send(API,desk,booking(1,3,at))); }
        finally { db.update("update staff set is_active=1 where id=3"); }
    }

    @Test void portalOwnerAndCancellationRelease() throws Exception {
        var form=booking(2,3,tomorrow+"T08:00");
        assertEquals(200,send("/api/portal/appointments",patient,form));
        int id=count("select id from appointment where patient_id=1");
        assertEquals(409,send(API+"/self/by-doctor",patient,booking(1,4,tomorrow+"T09:30")));
        assertEquals(409,send(API+"/"+id+"/check-in",desk,Map.of()));
        assertEquals(200,send(API+"/"+id+"/cancel",patient,Map.of()));
        assertEquals(200,send(API,desk,form));
    }

    @Test void sameDoctorSameSlot() throws Exception {
        var at=tomorrow+"T09:00";
        assertEquals(List.of(200,409),race(() -> send(API,desk,booking(2,3,at)),
                () -> send("/api/portal/appointments",patient,booking(1,3,at))));
        assertEquals(1,count("select count(*) from appointment"));
    }

    @Test void samePatientDifferentDoctors() throws Exception {
        var at=tomorrow+"T10:00";
        assertEquals(List.of(200,409),race(() -> send(API,desk,booking(1,3,at)),
                () -> send(API,desk,booking(1,4,at))));
    }

    @Test void checkInVersusDirectEncounter() throws Exception {
        seed(11,1,3);
        var body=Map.of("appointmentId",11,"patientId",1,"doctorId",3,"departmentId",1);
        assertEquals(List.of(200,409),race(() -> send(API+"/11/check-in",desk,Map.of()),
                () -> send("/api/encounters",desk,body)));
        assertEquals(1,count("select count(*) from encounter where appointment_id=11 and status='WAITING'"));
        assertEquals(1,count("select count(*) from appointment where id=11 and status='COMPLETED'"));
        assertEquals(409,send(API+"/11/done",desk,Map.of()));
    }

    @Test void queueSharedBetweenWalkInAndCheckIn() throws Exception {
        seed(11,1,3);
        db.update("insert into encounter(patient_id,department_id,visit_date,queue_number) values(1,1,?,99)",today.minusDays(1).atTime(9,0));
        var walk=Map.of("patientId",2,"doctorId",4,"departmentId",1,"encounterType","OPD");
        assertEquals(List.of(200,200),race(() -> send(API+"/11/check-in",desk,Map.of()),
                () -> send("/api/encounters",desk,walk)));
        assertEquals(List.of(1,2),db.queryForList("select queue_number from encounter where visit_date>=? order by queue_number",
                Integer.class,today.atStartOfDay()));
    }

    @Test void twoDifferentAppointmentsOneDepartment() throws Exception {
        seed(11,1,3);
        seed(12,2,4);
        assertEquals(List.of(200,200),race(() -> send(API+"/11/check-in",desk,Map.of()),
                () -> send(API+"/12/check-in",desk,Map.of())));
        assertEquals(2,count("select count(distinct queue_number) from encounter"));
    }

    @Test void disabledDoctorAndDeletedPatientCannotBeAdmitted() throws Exception {
        seed(11,1,3);
        db.update("update user_account set is_active=0 where id=3");
        try { assertEquals(404,send(API+"/11/check-in",desk,Map.of())); }
        finally { db.update("update user_account set is_active=1 where id=3"); }
        db.update("update patient set is_deleted=1 where id=1");
        try { assertEquals(404,send(API+"/11/check-in",desk,Map.of())); }
        finally { db.update("update patient set is_deleted=0 where id=1"); }
        assertEquals(0,count("select count(*) from encounter"));
        assertEquals(1,count("select count(*) from appointment where status='SCHEDULED'"));
    }

    @Test void cancelledAndLegacyOffGridAppointments() throws Exception {
        seed(11,1,3);
        assertEquals(200,send(API+"/11/cancel",desk,Map.of()));
        assertEquals(409,send(API+"/11/check-in",desk,Map.of()));
        db.update("insert into appointment(patient_id,department_id,doctor_id,scheduled_at,status) values (1,1,3,?,'SCHEDULED')",
                today.plusDays(1).atTime(9,15));
        for(String hour:List.of("09:00","09:30")) {
            assertEquals(409,send(API,desk,booking(2,3,tomorrow+"T"+hour)));
        }
        assertEquals(200,send(API,desk,booking(2,3,tomorrow+"T10:00")));
    }

    @Test void invalidLegacyBookingAndMismatch() throws Exception {
        seed(11,1,3);
        assertEquals(409,send("/api/encounters",desk,Map.of("appointmentId",11,"patientId",2,"doctorId",3,"departmentId",1)));
        db.update("update appointment set doctor_id=null where id=11");
        assertEquals(409,send(API+"/11/check-in",desk,Map.of()));
        assertEquals(0,count("select count(*) from encounter"));
        assertEquals(1,count("select count(*) from appointment where id=11 and status='SCHEDULED'"));
    }
}
