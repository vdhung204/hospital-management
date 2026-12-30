package com.hospital.hospitalmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.hospitalmis.service.AccountActivationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm174_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Transactional
class AuthenticationFlowIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccountActivationService codes;
    @Autowired jakarta.persistence.EntityManager entities;

    @BeforeEach void setup() {
        db.update("insert into role(id,code,name) values(1,'PATIENT','Patient')");
    }

    @Test void protectedApiRejectsAnonymousAndInvalidToken() throws Exception {
        mvc.perform(get("/api/portal/encounters")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/portal/encounters").header("Authorization","Bearer invalid"))
                .andExpect(status().isUnauthorized());
    }

    private String register(int expectedStatus) throws Exception {
        var body = Map.of("username","new_patient","fullName","Test Patient",
                "phone","0900000237","password","test-only-password-237");
        return mvc.perform(post("/api/auth/register/patient").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(body)))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
    }

    @Test void registrationIssuesUsableTokenAndRejectsDuplicate() throws Exception {
        String token = json.readTree(register(200)).path("accessToken").asText();
        assertFalse(token.isBlank());
        mvc.perform(get("/api/portal/encounters").header("Authorization","Bearer " + token))
                .andExpect(status().isOk());
        register(409);
        assertEquals(1, db.queryForObject("select count(*) from patient where phone='0900000237'", Integer.class));
    }

    private String issue() {
        db.update("insert into patient(id,patient_code,full_name,is_deleted) values(1,'P1','Demo',0)");
        db.update("insert into user_account(id,username,password_hash,is_active,patient_id,activation_pending) values(31,'pending_test','unused',0,1,1)");
        db.update("insert into user_role(user_id,role_id) values(31,1)");
        String code = codes.issueForPatient(1L).activationCode();
        flushAndClear();
        return code;
    }

    private void flushAndClear() {
        entities.flush();
        entities.clear();
    }

    private void activate(String code, int expected) throws Exception {
        var body = Map.of("username","pending_test","activationCode",code,"newPassword","test-only-password-237");
        mvc.perform(post("/api/auth/activate").contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body)))
                .andExpect(status().is(expected));
        flushAndClear();
    }

    @Test void expiredCodeCannotActivateAccount() throws Exception {
        String code = issue();
        db.update("update account_activation set expires_at=created_at where user_id=31");
        activate(code,400);
        assertEquals(1, db.queryForObject("select count(*) from user_account where id=31 and is_active=0 and activation_pending=1",Integer.class));
    }

    @Test void fifthFailureRevokesCodeAndReissueWorks() throws Exception {
        String code = issue();
        String wrong = code.equals("00000000") ? "11111111" : "00000000";
        for (int i=1; i<=5; i++) {
            activate(wrong,400);
            assertEquals(i, db.queryForObject("select failed_attempts from account_activation where user_id=31",Integer.class));
        }
        assertEquals(1, db.queryForObject("select count(*) from account_activation where user_id=31 and revoked_at is not null",Integer.class));
        activate(code,400);
        String fresh = codes.issueForPatient(1L).activationCode();
        flushAndClear();
        activate(fresh,200);
        activate(fresh,400);
    }

    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;

    private String loginStaff(String username, String password) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn();
        return "Bearer " + json.readTree(result.getResponse().getContentAsByteArray()).get("accessToken").asText();
    }

    @Test void adminCreatesTechniciansWithEmptyOptionalFieldsAndTheyCanOpenImaging() throws Exception {
        String password = "staff-test-password-only";
        db.update("insert into role(id,code,name) values(2,'ADMIN','Admin'),(3,'TECHNICIAN','Technician')");
        db.update("insert into department(id,code,name,is_deleted) values(3,'IMG','Imaging',0)");
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(40,'admin_test',?,1,0)",
                encoder.encode(password));
        db.update("insert into user_role(user_id,role_id) values(40,2)");
        String admin = loginStaff("admin_test", password);
        mvc.perform(get("/api/staffs/roles").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.code == 'TECHNICIAN')]").isNotEmpty());
        for (String name : java.util.List.of("tech_a", "tech_b")) {
            var body = Map.of("username", name, "password", password, "fullName", name,
                    "staffType", "TECHNICIAN", "departmentId", 3, "email", "", "phone", " ", "idNumber", "");
            mvc.perform(post("/api/auth/admin/register/staff").header("Authorization", admin)
                            .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("ROLE_TECHNICIAN"));
            flushAndClear();
        }
        assertEquals(2, db.queryForObject("select count(*) from staff where staff_type='TECHNICIAN' and department_id=3 " +
                "and phone is null and email is null and id_number is null and is_active=1 and is_deleted=0", Integer.class));
        String tech = loginStaff("tech_a", password);
        mvc.perform(get("/api/clinical-orders/pending-imaging").header("Authorization", tech))
                .andExpect(status().isOk());
        mvc.perform(get("/api/staffs/roles").header("Authorization", tech))
                .andExpect(status().isForbidden());
    }
}
