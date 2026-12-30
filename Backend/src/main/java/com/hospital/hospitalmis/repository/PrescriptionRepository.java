package com.hospital.hospitalmis.repository;

import org.springframework.data.jpa.repository.Lock;
import com.hospital.hospitalmis.entity.Prescription;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    // tất cả đơn của 1 encounter
    List<Prescription> findByEncounter_Id(Long encounterId);

    @Query("""
                SELECT p
                FROM Prescription p
                JOIN p.encounter e
                WHERE p.status = 'ACTIVE'
                    AND e.status = 'COMPLETED'
                    AND e.isDeleted = false
                ORDER BY p.createdAt DESC
            """)
    List<Prescription> findPendingPrescriptions();

    long countByCreatedAtBetween(LocalDateTime start, LocalDateTime end);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT p
                FROM Prescription p
                WHERE p.id = :id
            """)
    Optional<Prescription> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT p
                FROM Prescription p
                WHERE p.encounter.id = :encounterId
                ORDER BY p.id
            """)
    List<Prescription> findByEncounterIdForUpdate(
            @Param("encounterId") Long encounterId);
}
