package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.ClinicalOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

public interface ClinicalOrderItemRepository extends JpaRepository<ClinicalOrderItem, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ClinicalOrderItem i where i.id = :id")
    Optional<ClinicalOrderItem> findForUpdate(@Param("id") Long id);

    List<ClinicalOrderItem> findByClinicalOrder_Id(Long orderId);
    List<ClinicalOrderItem> findByClinicalOrder_Encounter_IdAndItemType(Long encounterId, String itemType);
    List<ClinicalOrderItem> findByClinicalOrder_Encounter_Id(Long encounterId);
    // Lấy danh sách chờ theo loại (LAB_TEST hoặc IMG_PROC) và trạng thái (ORDERED)
    @Query("SELECT i FROM ClinicalOrderItem i " +
            "WHERE i.itemType = :itemType " +
            "AND i.status = 'ORDERED' " +
            "AND (:doctorId IS NULL OR i.clinicalOrder.encounter.doctorId = :doctorId) " +
            "AND i.clinicalOrder.encounter.isDeleted = false " +
            "AND i.clinicalOrder.encounter.status = 'IN_PROGRESS'") // Chỉ lấy của ca đang khám
    List<ClinicalOrderItem> findPendingItems(@Param("itemType") String itemType, @Param("doctorId") Long doctorId);
}
