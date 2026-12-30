package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByRefNumber(String refNumber);

    boolean existsByInvoice_Id(Long invoiceId);

    List<Payment> findByInvoice_Id(Long invoiceId);
}
