package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.DispenseItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface DispenseItemRepository
        extends JpaRepository<DispenseItem, Long> {

    @EntityGraph(attributePaths = {
        "drugBatch",
        "drugBatch.drug"
    })
    List<DispenseItem> findByDispense_Id(
        Long dispenseId
    );

    @EntityGraph(attributePaths = {
        "drugBatch",
        "drugBatch.drug"
    })
    List<DispenseItem> findByDispense_IdIn(
        Collection<Long> dispenseIds
    );
}