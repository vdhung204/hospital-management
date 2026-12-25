package com.hospital.hospitalmis.repository;

import java.util.List;
import com.hospital.hospitalmis.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByUsername(String username);
    List<UserAccount> findByPatientId(Long patientId);
}
