package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.controller.DrugBatchController;
import com.hospital.hospitalmis.controller.InventoryController;
import com.hospital.hospitalmis.dto.inventory.StockImportRequest;
import com.hospital.hospitalmis.dto.master.DrugBatchRequest;
import com.hospital.hospitalmis.service.InventoryService;
import com.hospital.hospitalmis.service.DrugBatchService;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import com.hospital.hospitalmis.dto.pharmacy.DispenseCreateRequest;
import com.hospital.hospitalmis.dto.pharmacy.DispenseItemCreateRequest;
import com.hospital.hospitalmis.service.DispenseService;
import com.hospital.hospitalmis.service.StaffAccessService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

// Run explicitly on a disposable local MySQL 8 instance with performance_schema enabled.
// The test commits real rows. Use a fresh hm16_test database and discard it after testing.
@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm16_test?allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=update"
})
class DispenseConcurrencyIT {
    @Autowired JdbcTemplate sql;
    @Autowired TransactionTemplate tx;
    @Autowired DispenseService service;
    @MockitoBean StaffAccessService staffAccess;
    @MockitoBean com.hospital.hospitalmis.service.BillingLedger ledger; // Kiểm thử cạnh tranh tồn kho sau khi đã thu đủ.
    @Autowired InventoryService inventory;
    @Autowired DrugBatchService batches;
    @Autowired InventoryController importApi;
    @Autowired DrugBatchController batchApi;

    private void awaitLock(long connection, String table) {
        // Hold the first transaction open until InnoDB confirms the other one is waiting.
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < end) {
            Integer waiting = sql.queryForObject("""
                    SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                    JOIN performance_schema.threads t ON t.thread_id=w.blocking_thread_id
                    JOIN performance_schema.data_locks l ON l.engine_lock_id=w.requesting_engine_lock_id
                    WHERE t.processlist_id=? AND l.object_schema=database() AND l.object_name=?
                    """, Integer.class, connection, table);
            if (waiting > 0) return;
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(30));
        }
        fail("No InnoDB lock wait observed");
    }

    private record Fixture(String code, long drug, long rx, LocalDate expiry) {
        StockImportRequest inbound(int quantity) {
            var req = new StockImportRequest();
            req.setDrugId(drug);
            req.setBatchNumber(code);
            req.setExpiryDate(expiry);
            req.setQuantity(quantity);
            return req;
        }
    }

    private Fixture fixture() {
        return tx.execute(status -> {
            String code = UUID.randomUUID().toString().substring(0, 12);
            long patient = insert("insert into patient(patient_code,full_name,is_deleted) values (?,'TEST',0)", code);
            long item = insert("insert into service_item(code,name,service_type,is_deleted) values (?,'TEST','DRUG',0)", code);
            long drug = insert("insert into drug(code,name,service_item_id,is_deleted) values (?,'TEST',?,0)", code, item);
            return new Fixture(code, drug, prescription(patient, drug, 8), LocalDate.now().plusYears(1));
        });
    }

    private long batchId(Fixture f) {
        return sql.queryForObject("select id from drug_batch where drug_id=? and batch_number=?",
                Long.class, f.drug(), f.code());
    }

    private void assertBalance(Fixture f, int expected, int movements) {
        // queryForObject also rejects duplicate batches for this drug.
        assertEquals(expected, sql.queryForObject("select quantity_on_hand from drug_batch where drug_id=?",
                Integer.class, f.drug()));
        assertEquals(expected, sql.queryForObject("select sum(quantity) from stock_transaction where drug_batch_id=?",
                Integer.class, batchId(f)));
        assertEquals(movements, sql.queryForObject("select count(*) from stock_transaction where drug_batch_id=?",
                Integer.class, batchId(f)));
    }

    private void overlap(Runnable first, Runnable next, String table) throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> result = tx.execute(status -> {
                first.run();
                long connection = sql.queryForObject("select connection_id()", Long.class);
                var pending = pool.submit(next);
                awaitLock(connection, table);
                return pending;
            });
            result.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void simultaneousFirstImports() throws Exception {
        var f = fixture();
        var padded = f.inbound(10);
        padded.setBatchNumber(" " + f.code() + " ");
        overlap(() -> inventory.createImport(padded), () -> inventory.createImport(f.inbound(7)), "drug");
        assertBalance(f, 17, 2);
    }

    @Test void simultaneousRestocks() throws Exception {
        var f = fixture();
        inventory.createImport(f.inbound(20));
        overlap(() -> inventory.createImport(f.inbound(10)), () -> inventory.createImport(f.inbound(7)), "drug");
        assertBalance(f, 37, 3);
    }

    @Test void importWaitsForDispense() throws Exception {
        var f = fixture();
        inventory.createImport(f.inbound(20));
        long batch = batchId(f);
        overlap(() -> service.createDispense(request(f.rx(), batch, 8)),
                () -> inventory.createImport(f.inbound(10)), "drug_batch");
        assertBalance(f, 22, 3);
    }

    @Test void dispenseWaitsForImport() throws Exception {
        var f = fixture();
        inventory.createImport(f.inbound(3));
        long batch = batchId(f);
        overlap(() -> inventory.createImport(f.inbound(10)),
                () -> service.createDispense(request(f.rx(), batch, 8)), "drug_batch");
        assertBalance(f, 5, 3);
    }

    private void login(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @AfterEach void clearLogin() { SecurityContextHolder.clearContext(); }

    @Test void conflictingExpiryPreservesStatusAndStock() {
        var f = fixture();
        login("PHARMACIST");
        assertEquals(200, importApi.importStock(f.inbound(10)).getStatusCode().value());
        var conflict = f.inbound(2);
        conflict.setExpiryDate(f.expiry().plusDays(1));
        assertEquals(409, assertThrows(AppException.class, () -> importApi.importStock(conflict)).getErrorCode());
        assertBalance(f, 10, 1);
    }

    @Test void patientCannotReadOrImport() {
        login("PATIENT");
        assertThrows(AccessDeniedException.class, () -> importApi.importStock(new StockImportRequest()));
        assertThrows(AccessDeniedException.class, batchApi::getAll);
        assertThrows(AccessDeniedException.class, () -> batchApi.allocate(null));
    }

    @Test void nonemptyBatchCannotBeDeletedOrOverwritten() {
        var f = fixture();
        inventory.createImport(f.inbound(10));
        long id = batchId(f);
        login("PHARMACIST");
        assertThrows(AccessDeniedException.class, () -> batchApi.delete(id));
        login("ADMIN");
        assertThrows(AccessDeniedException.class, () -> batchApi.create(null));
        assertEquals(409, assertThrows(AppException.class, () -> batchApi.delete(id)).getErrorCode());
        var edit = new DrugBatchRequest();
        edit.setExpiryDate(f.expiry());
        edit.setQuantityOnHand(100);
        assertEquals(409, assertThrows(AppException.class, () -> batchApi.update(id, edit)).getErrorCode());
        assertBalance(f, 10, 1);
    }

    @Test void deletedBatchHiddenAndUnavailable() {
        var f = fixture();
        inventory.createImport(f.inbound(8));
        long id = batchId(f);
        service.createDispense(request(f.rx(), id, 8));
        login("ADMIN");
        batchApi.delete(id);
        assertTrue(sql.queryForObject("select is_deleted from drug_batch where id=?", Boolean.class, id));
        assertEquals(404, assertThrows(AppException.class, () -> batches.getById(id)).getErrorCode());
        assertTrue(batches.getByDrug(f.drug()).isEmpty());
        assertTrue(batches.getAll().stream().noneMatch(b -> b.getId().equals(id)));
        assertEquals(409, assertThrows(AppException.class, () -> importApi.importStock(f.inbound(1))).getErrorCode());
        assertBalance(f, 0, 2);
    }

    @Test void allocationIgnoresDeletedLegacyBatchWithStock() {
        var f = fixture();
        inventory.createImport(f.inbound(10));
        sql.update("update drug_batch set is_deleted=1 where id=?", batchId(f));
        assertEquals(0, batches.allocateBatches(f.drug(), 5).getTotalAllocated());
    }


    private long insert(String statement, Object... args) {
        sql.update(statement, args);
        return sql.queryForObject("select last_insert_id()", Long.class);
    }

    private long prescription(long patient, long drug, int quantity) {
        long visit = insert("insert into encounter(patient_id,visit_date,status,is_deleted) values (?,now(),'COMPLETED',0)", patient);
        long rx = insert("insert into prescription(encounter_id,created_at,status) values (?,now(),'ACTIVE')", visit);
        sql.update("insert into prescription_item(prescription_id,drug_id,quantity) values (?,?,?)", rx, drug, quantity);
        return rx;
    }

    private DispenseCreateRequest request(long rx, long batch, int qty) {
        var line = new DispenseItemCreateRequest();
        line.setDrugBatchId(batch);
        line.setQuantity(qty);
        var req = new DispenseCreateRequest();
        req.setPrescriptionId(rx);
        req.setItems(List.of(line));
        return req;
    }

    @Test void samePrescription() throws Exception { race(true); }
    @Test void sameBatch() throws Exception { race(false); }

    private void race(boolean sameRx) throws Exception {
        String code = UUID.randomUUID().toString().substring(0, 12);
        long[] ids = tx.execute(status -> {
            long patient = insert("insert into patient(patient_code,full_name,is_deleted) values (?,'TEST',0)", code);
            long item = insert("insert into service_item(code,name,service_type,is_deleted) values (?,'TEST','DRUG',0)", code);
            long drug = insert("insert into drug(code,name,service_item_id,is_deleted) values (?,'TEST',?,0)", code, item);
            long batch = insert("insert into drug_batch(drug_id,batch_number,expiry_date,quantity_on_hand,is_deleted) values (?,?,current_date+interval 1 year,?,0)", drug, code, sameRx ? 20 : 10);
            long first = prescription(patient, drug, 8);
            return new long[]{batch, first, sameRx ? first : prescription(patient, drug, 7)};
        });
        long batch = ids[0], first = ids[1], second = ids[2];
        var pool = Executors.newSingleThreadExecutor();
        var blocked = new CompletableFuture<Future<Integer>>();
        try {
            tx.executeWithoutResult(status -> {
                service.createDispense(request(first, batch, 8));
                long connection = sql.queryForObject("select connection_id()", Long.class);
                blocked.complete(pool.submit(() -> {
                    try {
                        service.createDispense(request(second, batch, sameRx ? 8 : 7));
                        return 200;
                    } catch (AppException e) {
                        return e.getErrorCode();
                    }
                }));
                awaitLock(connection, sameRx ? "prescription" : "drug_batch");
            });
            assertEquals(409, blocked.join().get(10, TimeUnit.SECONDS));
            assertEquals(sameRx ? 12 : 2, sql.queryForObject("select quantity_on_hand from drug_batch where id=?", Integer.class, batch));
            assertEquals(1, sql.queryForObject("select count(*) from dispense where prescription_id in (?,?)", Integer.class, first, second));
            assertEquals(1, sql.queryForObject("select count(*) from stock_transaction where drug_batch_id=? and quantity=-8", Integer.class, batch));
            assertEquals("DONE", sql.queryForObject("select status from prescription where id=?", String.class, first));
            if (!sameRx) assertEquals("ACTIVE", sql.queryForObject("select status from prescription where id=?", String.class, second));
        } finally {
            pool.shutdownNow();
        }
    }
}
