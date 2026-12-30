package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.pharmacy.DispenseDetailDto;
import com.hospital.hospitalmis.repository.PrescriptionRepository;
import com.hospital.hospitalmis.service.DispenseService;
import jakarta.persistence.EntityManager;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

// Isolated MySQL schema, no existing tickets. Each test rolls back its own fixture.
@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm174_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=update",
    "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.hospital.hospitalmis.DispenseQueryIT$Counter"
})
@Transactional
class DispenseQueryIT {
    @Autowired JdbcTemplate db;
    @Autowired EntityManager em;
    @Autowired DispenseService service;
    @Autowired PrescriptionRepository prescriptions;

    @Test void pendingRequiresActivePrescriptionAndCompletedVisit() {
        for (int id = 1; id <= 6; id++) {
            db.update("insert into patient(id,patient_code,full_name,is_deleted) values(?,?,?,0)", id,"P"+id,"Patient"+id);
            db.update("insert into encounter(id,patient_id,visit_date,status,is_deleted) values(?,?,now(),?,?)",
                    id, id, id == 2 ? "IN_PROGRESS" : id == 3 ? "WAITING" : "COMPLETED", id == 4);
            db.update("insert into prescription(id,encounter_id,created_at,status) values(?,?,now(),?)",
                    id, id, id == 5 ? "DONE" : id == 6 ? "CANCELLED" : "ACTIVE");
        }
        assertEquals(List.of(1L), prescriptions.findPendingPrescriptions().stream().map(p -> p.getId()).toList());
    }

    public static class Counter implements StatementInspector {
        static final ThreadLocal<Integer> count = new ThreadLocal<>();
        @Override public String inspect(String sql) {
            Integer current = count.get();
            if (current != null) count.set(current + 1);
            return sql;
        }
    }

    private <T> T measure(String name, int limit, Supplier<T> operation) {
        em.clear();
        Counter.count.set(0);
        try {
            T result = operation.get();
            int statements = Counter.count.get();
            System.out.println("QUERY_COUNT " + name + " = " + statements);
            assertTrue(statements <= limit, name + " executed " + statements + " statements");
            return result;
        } finally {
            Counter.count.remove();
        }
    }

    private void seedCatalog() {
        db.update("insert into user_account(id,username,password_hash,is_active,activation_pending) values(1,'test_user','unused',1,0)");
        db.update("insert into staff(id,user_id,staff_code,full_name,staff_type,is_active) values(1,1,'T1','Pharmacist','PHARMACIST',1)");
        for (int n=1; n<=5; n++) {
            db.update("insert into service_item(id,code,name,service_type,is_deleted) values (?,?,?,'DRUG',0)", n,"S"+n,"Service"+n);
            db.update("insert into drug(id,code,name,service_item_id,is_deleted) values (?,?,?,?,0)", n,"D"+n,"Drug"+n,n);
            db.update("insert into drug_batch(id,drug_id,batch_number,expiry_date,quantity_on_hand,is_deleted) values(?,?,?,current_date+interval 1 year,1000,0)",n,n,"B"+n);
        }
    }

    private void seedTicket(int id, boolean withItems) {
        db.update("insert into patient(id,patient_code,full_name,is_deleted) values(?,?,?,0)",id,"P"+id,"Patient"+id);
        db.update("insert into encounter(id,patient_id,visit_date,status,is_deleted) values(?,?,now(),'COMPLETED',0)",id,id);
        db.update("insert into prescription(id,encounter_id,created_at,status) values(?,?,now(),'DONE')",id,id);
        db.update("insert into dispense(id,prescription_id,pharmacist_id,dispensed_at,status) values(?,?,1,timestampadd(second,?,now()),'COMPLETED')",id,id,id);
        if (withItems) {
            for (int n=1; n<=5; n++) {
                db.update("insert into dispense_item(dispense_id,drug_batch_id,quantity) values(?,?,?)",id,n,id+n);
            }
        }
    }

    private void checkTicket(DispenseDetailDto dto) {
        assertEquals("Patient"+dto.getId(), dto.getPatientName());
        assertEquals("Pharmacist", dto.getPharmacistName());
        assertEquals(5, dto.getItems().size());
        assertEquals(5, dto.getItems().stream().map(i -> i.getBatchId()).distinct().count());
        dto.getItems().forEach(i -> {
            assertEquals("Drug"+i.getBatchId(), i.getDrugName());
            assertEquals(dto.getId()+i.getBatchId(), i.getQuantity().longValue());
        });
    }

    @Test void boundedReads() {
        seedCatalog();
        assertTrue(measure("empty", 1, service::getAll).isEmpty());
        for (int n=1; n<=100; n++) {
            seedTicket(n, true);
            if (n == 1 || n == 10 || n == 100) {
                List<DispenseDetailDto> rows = measure("getAll/"+n, 2, service::getAll);
                assertEquals(n, rows.size());
                assertEquals(n, rows.getFirst().getId().intValue());
                rows.forEach(this::checkTicket);
            }
        }
        checkTicket(measure("getById", 2, () -> service.getById(42L)));
        var one = measure("getByPrescription", 2, () -> service.getByPrescription(42L));
        assertEquals(1, one.size());
        assertEquals(42L, one.getFirst().getId());
        checkTicket(one.getFirst());
        assertTrue(measure("noMatch", 1, () -> service.getByPrescription(999L)).isEmpty());
    }

    @Test void ticketWithoutItemsReturnsEmptyList() {
        seedCatalog();
        seedTicket(1, false);
        db.update("insert into appointment(id,patient_id,scheduled_at,status) values(1,1,now(),'DONE')");
        db.update("update encounter set appointment_id=1 where id=1");
        db.update("update dispense set pharmacist_id=null where id=1");
        var ticket = measure("noItems", 2, service::getAll).getFirst();
        assertNull(ticket.getPharmacistId());
        assertTrue(ticket.getItems().isEmpty());
    }
}
