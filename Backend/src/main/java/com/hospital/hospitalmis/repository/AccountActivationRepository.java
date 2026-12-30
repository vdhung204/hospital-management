package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.AccountActivation;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface AccountActivationRepository
        extends JpaRepository<AccountActivation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountActivation>
        findFirstByUser_IdAndUsedAtIsNullAndRevokedAtIsNullOrderByIdDesc(
            Long userId
        );

    List<AccountActivation>
        findByUser_IdAndUsedAtIsNullAndRevokedAtIsNull(
            Long userId
        );
}