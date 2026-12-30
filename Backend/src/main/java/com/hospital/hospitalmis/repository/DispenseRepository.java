package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Dispense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DispenseRepository extends JpaRepository<Dispense, Long> {

    List<Dispense> findByPrescriptionId(Long prescriptionId);

    // Nạp sẵn các quan hệ của phiếu, kể cả appointment được ánh xạ EAGER.
    String DETAIL_QUERY = """
            select d from Dispense d
            join fetch d.prescription p
            join fetch p.encounter e
            join fetch e.patient
            left join fetch e.appointment
            left join fetch d.pharmacist
            """;

    @Query(DETAIL_QUERY + "where d.id = :id")
    Optional<Dispense> findDetailById(@Param("id") Long id);

    @Query(DETAIL_QUERY + "where p.id = :prescriptionId")
    List<Dispense> findDetailsByPrescription_Id(@Param("prescriptionId") Long prescriptionId);

    @Query(DETAIL_QUERY + "order by d.dispensedAt desc")
    List<Dispense> findAllByOrderByDispensedAtDesc();
}
