package com.hospital.hospitalmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Uses the same disposable MySQL schema as DispenseQueryIT. Fixtures roll back per test.
@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm174_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureMockMvc(printOnlyOnFailure = false, print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@Transactional
class PortalAccessIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper json;
    @Autowired jakarta.persistence.EntityManager entities;
    @Autowired com.hospital.hospitalmis.service.StaffService staffService;
    String bearer;

    @BeforeEach void setup() throws Exception {
        db.update("insert into patient(id,patient_code,full_name,is_deleted) values(1,'P1','One',0),(2,'P2','Two',0)");
        db.update("insert into role(id,code,name) values(1,'PATIENT','Patient')");
        db.update("insert into user_account(id,username,password_hash,is_active,patient_id,activation_pending) values(31,'portal_test',?,1,1,0)",
                encoder.encode("test-only"));
        db.update("insert into user_role(user_id,role_id) values(31,1)");
        bearer = login("portal_test");
    }

    private String login(String username) throws Exception {
        return login(username, "test-only");
    }

    private String login(String username, String password) throws Exception {
        String result = mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(java.util.Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(result).get("accessToken").asText();
    }

    @Test void passwordChangeRevokesAllPreviousSessions() throws Exception {
        String second = login("portal_test");
        String url = "/api/portal/account/change-password";
        String password = "new-test-password-235";
        var body = json.createObjectNode().put("newPassword", password).put("confirmPassword", password);
        for (String old : new String[]{null, " ", "wrong"}) {
            mvc.perform(post(url).header("Authorization", bearer).contentType(APPLICATION_JSON)
                    .content(body.put("oldPassword", old).toString())).andExpect(status().isBadRequest());
        }
        String version = "select token_version from user_account where id=31";
        assertEquals(0L, db.queryForObject(version, Long.class));
        mvc.perform(post(url).header("Authorization", bearer).contentType(APPLICATION_JSON)
                .content(body.put("oldPassword", "test-only").toString())).andExpect(status().isOk());
        assertEquals(1L, db.queryForObject(version, Long.class));
        // Bulk JPQL updates bypass the persistence context shared by this test.
        entities.clear();
        for (String token : new String[]{bearer, second}) {
            mvc.perform(get("/api/portal/encounters").header("Authorization", token))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/portal/encounters").header("Authorization", login("portal_test", password)))
                .andExpect(status().isOk());
    }

    @Test void unlockingStaffDoesNotRestorePreviousSession() throws Exception {
        db.update("insert into role(id,code,name) values(2,'ADMIN','Admin')");
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(32,'admin_test',?,1,0)",
                encoder.encode("test-only"));
        db.update("insert into user_role(user_id,role_id) values(32,2)");
        db.update("insert into staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted) values(8,32,'ADM','Demo','ADMIN',1,0)");
        String token = login("admin_test");
        staffService.toggleStaffStatus(8L);
        entities.flush();
        entities.clear();
        staffService.toggleStaffStatus(8L);
        entities.flush();
        entities.clear();
        assertEquals(1L, db.queryForObject("select token_version from user_account where id=32", Long.class));
        mvc.perform(get("/api/staffs").header("Authorization", token)).andExpect(status().isUnauthorized());
        login("admin_test");
    }

    @Test void receptionIssuesByPatientIdAndPatientActivatesOnce() throws Exception {
        db.update("insert into role(id,code,name) values(2,'RECEPTIONIST','Reception')");
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(32,'desk',?,1,0)",
                encoder.encode("test-only"));
        db.update("insert into user_role(user_id,role_id) values(32,2)");
        db.update("insert into staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted) values(7,32,'R7','Desk','RECEPTIONIST',1,0)");
        String desk = login("desk");
        String created = mvc.perform(post("/api/patients").header("Authorization", desk)
                        .contentType(APPLICATION_JSON).content("{\"fullName\":\"Demo\",\"phone\":\"0900000023\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        String issue = "/api/patients/" + id + "/activation-code";
        mvc.perform(post(issue).header("Authorization", bearer)).andExpect(status().isForbidden());
        String response = mvc.perform(post(issue).header("Authorization", desk))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.username").value("0900000023"))
                .andReturn().getResponse().getContentAsString();
        String code = json.readTree(response).get("activationCode").asText();
        String password = "sample-password-for-test";
        String credentials = json.writeValueAsString(java.util.Map.of("username", "0900000023", "password", password));
        mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON).content(credentials))
                .andExpect(status().isUnauthorized());
        String body = json.writeValueAsString(java.util.Map.of("username", "0900000023",
                "activationCode", code, "newPassword", password));
        mvc.perform(post("/api/auth/activate").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/activate").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andExpect(jsonPath("$.patientId").value((int) id));
    }

    @Test void worklistAndResultAuthorFollowAuthenticatedStaff() throws Exception {
        db.update("insert into role(id,code,name) values(2,'DOCTOR','Doctor'),(3,'TECHNICIAN','Technician')");
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(32,'doc',?,1,0),(33,'tech',?,1,0)",
                encoder.encode("test-only"), encoder.encode("test-only"));
        db.update("insert into user_role(user_id,role_id) values(32,2),(33,3)");
        db.update("""
            insert into staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted) values
              (7,32,'D7','Dr Test','DOCTOR',1,0),(8,33,'T8','Tech Test','TECHNICIAN',1,0)
            """);
        db.update("""
            insert into encounter(id,patient_id,doctor_id,visit_date,status,is_deleted) values
              (1,1,7,now(),'IN_PROGRESS',0),(2,2,null,now(),'IN_PROGRESS',0)
            """);
        db.update("insert into service_item(id,code,name,service_type,is_deleted) values(1,'S1','Test','LAB',0)");
        db.update("insert into clinical_order(id,encounter_id,status,created_at) values(1,1,'ORDERED',now()),(2,2,'ORDERED',now())");
        db.update("""
            insert into clinical_order_item(id,clinical_order_id,service_item_id,item_type,status) values
              (1,1,1,'LAB_TEST','ORDERED'),(2,2,1,'LAB_TEST','ORDERED')
            """);
        String doctor = login("doc");
        String technician = login("tech");
        String pending = "/api/clinical-orders/pending-labs";
        mvc.perform(get(pending).header("Authorization", doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(pending).header("Authorization", technician))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        String url = "/api/orders/items/1/lab-results";
        String body = "{\"parameterName\":\"Test\",\"resultValue\":\"Demo\",\"validatedBy\":7}";
        mvc.perform(post(url).header("Authorization", doctor).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization", technician).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.validatedBy").value(8));
        mvc.perform(post(url).header("Authorization", technician).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test void historyIncludesMissingRelationsButExcludesDeletedAndForeignVisits() throws Exception {
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(32,'doctor_test','unused',1,0)");
        db.update("insert into staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted) values(7,32,'D7','Dr Test','DOCTOR',1,0)");
        db.update("""
            insert into encounter(id,patient_id,doctor_id,visit_date,status,is_deleted) values
              (1,1,7,now(),'COMPLETED',0),(2,1,7,now(),'COMPLETED',1),
              (3,1,null,now() - interval 1 day,'COMPLETED',0),(4,2,7,now(),'COMPLETED',0)
            """);
        mvc.perform(get("/api/portal/encounters").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].doctorName").value("Dr Test"))
                .andExpect(jsonPath("$[1].id").value(3));
        for (int id : new int[]{2, 4}) {
            mvc.perform(get("/api/portal/encounters/{id}", id).header("Authorization", bearer))
                    .andExpect(status().isNotFound());
        }
    }

    @Test void patientCanCancelOnlyOwnScheduledAppointment() throws Exception {
        db.update("""
            insert into appointment(id,patient_id,scheduled_at,status) values
              (1,1,now(),'SCHEDULED'),(2,2,now(),'SCHEDULED'),(3,1,now(),'COMPLETED')
            """);
        mvc.perform(post("/api/appointments/1/cancel").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/appointments/2/cancel").header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/appointments/3/cancel").header("Authorization", bearer))
                .andExpect(status().isConflict());
        assertEquals("SCHEDULED", db.queryForObject("select status from appointment where id=2", String.class));
    }

    @Test void patientCannotUseInternalScreens() throws Exception {
        for (String path : new String[]{"admin/audit-logs", "patients/1/insurance-cards", "appointments",
                "drugs", "clinical-orders/pending-labs", "dashboard/stats", "encounters/1/invoices"}) {
            mvc.perform(get("/api/" + path).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
    }
}
