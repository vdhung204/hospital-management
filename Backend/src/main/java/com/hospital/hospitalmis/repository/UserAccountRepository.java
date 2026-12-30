package com.hospital.hospitalmis.repository;

import java.util.List;
import com.hospital.hospitalmis.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("update UserAccount u set u.tokenVersion = u.tokenVersion + 1 where u.id = :id")
    int incrementTokenVersion(@Param("id") Long id);

    default void revokeAllSessions(Long id) {
        if (incrementTokenVersion(id) != 1) {
            throw new IllegalStateException("Không thể thu hồi phiên đăng nhập");
        }
    }

    Optional<UserAccount> findByUsername(String username);

    List<UserAccount> findByPatientId(Long patientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT u
                FROM UserAccount u
                WHERE u.id = :id
            """)
    Optional<UserAccount> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT u
                FROM UserAccount u
                WHERE u.username = :username
            """)
    Optional<UserAccount> findByUsernameForUpdate(@Param("username") String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT u
                FROM UserAccount u
                WHERE u.patientId = :patientId
                  AND u.activationPending = true
                ORDER BY u.id
            """)
    List<UserAccount> findPendingByPatientIdForUpdate(
            @Param("patientId") Long patientId);
}
