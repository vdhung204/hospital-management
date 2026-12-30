package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    java.util.Optional<Invoice> findByIdForUpdate(@Param("id") Long id);

    List<Invoice> findByEncounter_Id(Long encounterId);

    List<Invoice> findByPatient_Id(Long patientId);

    // Tính tổng tiền các hóa đơn ĐÃ THANH TOÁN (PAID) trong khoảng thời gian
    @Query("SELECT SUM(i.netAmount) FROM Invoice i " +
            "WHERE i.status = 'PAID' AND i.createdAt " +
            "BETWEEN :start AND :end")
    BigDecimal sumRevenue(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    // Thực thu theo ngày giao dịch, kể cả khoản thu một phần.
    @Query("SELECT SUM(p.amount) FROM Payment p WHERE p.paidAt BETWEEN :start AND :end " +
            "AND p.invoice.status IN ('PAID', 'PARTIAL')")
    BigDecimal sumTotalRevenue(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    // Tính tổng tiền BHYT chi trả trong ngày (để so sánh)
    @Query("SELECT SUM(i.totalInsuranceAmount) FROM Invoice i " +
            "WHERE i.createdAt BETWEEN :start AND :end " +
            "AND i.status IN ('PAID', 'PARTIAL')")
    BigDecimal sumInsuranceRevenue(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
