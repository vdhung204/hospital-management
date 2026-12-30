package com.hospital.hospitalmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Mỗi request commit riêng trong schema tạm của scripts/test-hospital.ps1.
@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm25_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaymentIT {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    String desk, admin, patient;

    @BeforeAll void fixture() throws Exception {
        db.update("insert into patient(id,patient_code,full_name,is_deleted) values(25,'TEST25','Test',0)");
        db.update("insert into service_item(id,code,name,service_type,is_deleted) values(29,'CONS_OPD','Checkup','CONSULT',0),(30,'DRUG29','Drug','DRUG',0)");
        db.update("insert into tariff(service_item_id,price,payer_type,effective_from) values(29,100,'CASH',current_date),(30,10,'CASH',current_date)");
        desk = user(51, "RECEPTIONIST");
        admin = user(52, "ADMIN");
        patient = user(53, "PATIENT");
    }

    String user(int id, String role) throws Exception {
        db.update("insert into role(id,code,name) values(?,?,?)", id, role, role);
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(?,?,?,1,0)",
                id, role, encoder.encode("test-only-25"));
        db.update("insert into user_role(user_id,role_id) values(?,?)", id,id);
        String body = mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("username",role,"password","test-only-25"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("accessToken").asText();
    }

    @BeforeEach void invoices() {
        db.update("delete from payment where invoice_id in (25,26)");
        db.update("delete from invoice where id in (25,26)");
        for (int id : List.of(25,26)) {
            db.update("""
                insert into invoice(id,patient_id,total_amount,discount,net_amount,status,created_at,
                    total_insurance_amount,total_patient_amount)
                values(?,25,120,20,100,'DRAFT',now(),0,120)
                """, id);
        }
    }

    int pay(String token, int id, double amount, String ref) throws Exception {
        return mvc.perform(post("/api/invoices/" + id + "/payments").header("Authorization", token)
                        .contentType(APPLICATION_JSON).content(json.writeValueAsBytes(
                                Map.of("amount",amount, "method","CASH","refNumber",ref))))
                .andReturn().getResponse().getStatus();
    }

    void verifyInvoice(String expected, int count, int total) {
        assertEquals(expected,db.queryForObject("select status from invoice where id=25",String.class));
        assertEquals(count,db.queryForObject("select count(*) from payment where invoice_id=25",Integer.class));
        assertEquals(total,db.queryForObject("select coalesce(sum(amount),0) from payment where invoice_id=25",Integer.class));
    }

    @Test void permissionAndMissingInvoice() throws Exception {
        mvc.perform(get("/api/invoices/25")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value(401));
        mvc.perform(get("/api/staffs").header("Authorization",patient))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value(403));
        assertEquals(403,pay(patient,25,10,"P"));
        assertEquals(404,pay(desk,999,10,"X"));
        verifyInvoice("DRAFT",0,0);
    }

    @Test void invalidInputAndMalformedJson() throws Exception {
        for (double value : new double[]{0,-1,1.001,1e13}) assertEquals(400,pay(desk,25,value,"X"));
        for (String ref : List.of(" ","x".repeat(101))) assertEquals(400,pay(desk,25,10,ref));
        for (String body : List.of("{","{}","{\"amount\":1,\"method\":\"OTHER\",\"refNumber\":\"X\"}")) {
            mvc.perform(post("/api/invoices/25/payments").header("Authorization",desk)
                    .contentType(APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value(400));
        }
        verifyInvoice("DRAFT",0,0);
    }

    @Test void partialFullAndOverpayment() throws Exception {
        assertEquals(200,pay(desk,25,40,"A"));
        assertEquals(409,pay(admin,25,61,"B"));
        verifyInvoice("PARTIAL",1,40);
        assertEquals(200,pay(admin,25,60,"B"));
        assertEquals(409,pay(desk,25,1,"C"));
        verifyInvoice("PAID",2,100);
    }

    @Test void duplicateReferenceAndDeletion() throws Exception {
        assertEquals(200,pay(desk,25,10," tx-a "));
        assertEquals(409,pay(admin,25,10,"TX-A"));
        assertEquals(409,pay(admin,26,10,"tx-a"));
        db.update("update invoice set status='DRAFT' where id=25");
        mvc.perform(delete("/api/invoices/25").header("Authorization",admin)).andExpect(status().isConflict());
        verifyInvoice("DRAFT",1,10);
    }

    @Test void cancelledInvoice() throws Exception {
        db.update("update invoice set status='CANCELLED' where id=25");
        assertEquals(409,pay(desk,25,1,"A"));
        verifyInvoice("CANCELLED",0,0);
    }

    void race(Callable<Integer> a, Callable<Integer> b) throws Exception {
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var x = pool.submit(() -> { gate.await(5,TimeUnit.SECONDS); return a.call(); });
            var y = pool.submit(() -> { gate.await(5,TimeUnit.SECONDS); return b.call(); });
            var results = List.of(x.get(15,TimeUnit.SECONDS), y.get(15,TimeUnit.SECONDS));
            assertEquals(List.of(200,409),results.stream().sorted().toList());
        }
    }

    @Test void concurrentCashiers() throws Exception {
        race(() -> pay(desk,25,70,"A"), () -> pay(admin,25,70,"B"));
        verifyInvoice("PARTIAL",1,70);
    }

    @Test void sameReferenceAcrossInvoices() throws Exception {
        race(() -> pay(desk,25,40,"A"), () -> pay(admin,26,40,"A"));
        assertEquals(1,db.queryForObject("select count(*) from payment where ref_number='A'",Integer.class));
    }

    @Test void invoiceUpdateFailureRollsBackPayment() throws Exception {
        db.execute("""
            CREATE TRIGGER test_fail_invoice BEFORE UPDATE ON invoice FOR EACH ROW
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'INTERNAL_TEST_FAILURE'
            """);
        try {
            var res = mvc.perform(post("/api/invoices/25/payments").header("Authorization",desk)
                            .contentType(APPLICATION_JSON)
                            .content("{\"amount\":20,\"method\":\"CARD\",\"refNumber\":\"A\"}"))
                    .andExpect(status().isInternalServerError()).andReturn().getResponse();
            assertFalse(res.getContentAsString().contains("INTERNAL_TEST_FAILURE"));
            verifyInvoice("DRAFT",0,0);
        } finally {
            db.execute("drop trigger test_fail_invoice");
        }
    }

    @Autowired com.hospital.hospitalmis.service.BillingLedger ledger;

    void completed(int id) {
        db.update("insert into encounter(id,patient_id,visit_date,status,is_deleted) values(?,25,now(),'COMPLETED',0)",id);
    }

    int issue(int visit) throws Exception {
        return mvc.perform(post("/api/encounters/"+visit+"/invoices/auto")
                .header("Authorization",desk).contentType(APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus();
    }

    @Test void searchDoesNotIssueAndOnlyShowsCompleted() throws Exception {
        completed(291);
        completed(292);
        db.update("update encounter set status='IN_PROGRESS' where id=292");
        String path = "/api/billing/encounters";
        mvc.perform(get(path).header("Authorization",patient)).andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization",desk).param("size","51")).andExpect(status().isBadRequest());
        mvc.perform(get(path).header("Authorization",admin).param("keyword","TEST25").param("encounterId","291")
                .param("paymentStatus","NOT_INVOICED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].encounterId").value(291));
        mvc.perform(get(path).header("Authorization",desk).param("encounterId","292"))
                .andExpect(jsonPath("$.items").isEmpty());
        assertEquals(409,issue(292));
        assertEquals(0,db.queryForObject("select count(*) from invoice where encounter_id in (291,292)",Integer.class));
    }

    @Test void concurrentBillingAndReissueCancelledDraft() throws Exception {
        completed(293);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(() -> issue(293));
            var b=pool.submit(() -> issue(293));
            assertEquals(List.of(200,409),List.of(a.get(),b.get()).stream().sorted().toList());
        } finally { pool.shutdownNow(); }
        int bill=db.queryForObject("select id from invoice where encounter_id=293",Integer.class);
        mvc.perform(delete("/api/invoices/"+bill).header("Authorization",desk)).andExpect(status().isNoContent());
        assertEquals("CANCELLED",ledger.visit(293).paymentStatus());
        mvc.perform(get("/api/encounters/293/billing-preview").header("Authorization",desk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.services[0].billed").value(false));
        assertEquals(200,issue(293));
        assertEquals("DRAFT",ledger.visit(293).paymentStatus());
    }

    @Test void dispensingRequiresAllChargesAndMatchingPaymentHistory() throws Exception {
        completed(294);
        db.update("insert into drug(id,code,name,service_item_id,is_deleted) values(29,'D29','Example',30,0)");
        db.update("insert into prescription(id,encounter_id,created_at,status) values(29,294,now(),'ACTIVE')");
        db.update("insert into prescription_item(id,prescription_id,drug_id,quantity) values(29,29,29,2)");
        assertThrows(com.hospital.hospitalmis.dto.exception.AppException.class,()->ledger.requirePaid(294));
        assertEquals(200,issue(294));
        int id=db.queryForObject("select id from invoice where encounter_id=294",Integer.class);
        assertEquals(120,ledger.visit(294).netAmount().intValueExact());
        assertEquals(200,pay(desk,id,40,"TASK29-A"));
        assertEquals("PARTIAL",ledger.visit(294).paymentStatus());
        assertThrows(com.hospital.hospitalmis.dto.exception.AppException.class,()->ledger.requirePaid(294));
        assertEquals(200,pay(desk,id,80,"TASK29-B"));
        ledger.requirePaid(294);
        assertTrue(ledger.paidVisits(List.of(294L)).contains(294L));
        db.update("update invoice_line set quantity=1 where invoice_id=? and source_type='DRUG'",id);
        assertEquals("REVIEW",ledger.visit(294).paymentStatus());
        db.update("update invoice_line set quantity=2 where invoice_id=? and source_type='DRUG'",id);
        db.update("update payment set amount=30 where ref_number='TASK29-A'");
        assertThrows(com.hospital.hospitalmis.dto.exception.AppException.class,()->ledger.requirePaid(294));
    }

    @Test void additionalChargeMustBeBilledBeforeCollecting() throws Exception {
        completed(295);
        assertEquals(200,issue(295));
        int bill=db.queryForObject("select id from invoice where encounter_id=295",Integer.class);
        db.update("insert into drug(id,code,name,service_item_id,is_deleted) values(95,'D95','Drug',30,0)");
        db.update("insert into prescription(id,encounter_id,created_at,status) values(95,295,now(),'ACTIVE')");
        db.update("insert into prescription_item(id,prescription_id,drug_id,quantity) values(95,95,95,2)");
        assertEquals("INCOMPLETE",ledger.visit(295).paymentStatus());
        assertEquals(409,pay(desk,bill,100,"T29-DEFER"));
        assertEquals(200,issue(295));
        assertEquals(409,issue(295));
        int second=db.queryForObject("select max(id) from invoice where encounter_id=295",Integer.class);
        assertEquals(200,pay(desk,bill,100,"T29-295A"));
        assertEquals("PARTIAL",ledger.visit(295).paymentStatus());
        assertEquals(200,pay(desk,second,20,"T29-295B"));
        ledger.requirePaid(295);
    }

    @Test void cannotBillForeignOrInventedSource() throws Exception {
        completed(296);
        mvc.perform(post("/api/invoices").header("Authorization",desk).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("encounterId",296,"patientId",25,
                        "lines",List.of(Map.of("serviceItemId",29,"quantity",1,"sourceType","CONSULT","sourceId",291))))))
                .andExpect(status().isConflict());
        assertEquals("NOT_INVOICED",ledger.visit(296).paymentStatus());
    }
}
