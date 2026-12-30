package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Drug;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DrugRepository extends JpaRepository<Drug, Long> {
    boolean existsByCode(String code);
    List<Drug> findByIsDeletedFalse();

    // Tìm theo ID và chưa xóa
    Optional<Drug> findByIdAndIsDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT d
        FROM Drug d
        WHERE d.id = :id
        AND d.isDeleted = false
    """)
    Optional<Drug> findActiveByIdForUpdate(@Param("id") Long id);
}
