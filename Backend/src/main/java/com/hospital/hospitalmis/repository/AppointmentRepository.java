package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Appointment> findByIdAndPatient_Id(Long id, Long patientId);

    // Thay thế hàm search cũ bằng @Query này:
    @Query("SELECT a FROM Appointment a WHERE " +
            "(:patientId IS NULL OR a.patient.id = :patientId) AND " +
            "(:doctorId IS NULL OR a.doctor.id = :doctorId) AND " +
            "(:fromDate IS NULL OR a.scheduledAt >= :fromDate) AND " +
            "(:status IS NULL OR a.status = :status)")
    List<Appointment> searchAppointments(@Param("patientId") Long patientId,
                                         @Param("doctorId") Long doctorId,
                                         @Param("fromDate") LocalDateTime fromDate,
                                         @Param("status") String status);
    List<Appointment> findByPatient_Id(Long patientId);
    List<Appointment> findByPatientIdOrderByScheduledAtDesc(Long patientId);

    List<Appointment> findByDepartment_Id(Long departmentId);

    List<Appointment> findByDoctor_Id(Long doctorId);

    List<Appointment> findByScheduledAtBetween(LocalDateTime from, LocalDateTime to);
    List<Appointment> findByPatientIdAndScheduledAtAfterOrderByScheduledAtAsc(Long patientId, LocalDateTime now);
    List<Appointment> findByDoctorIdAndScheduledAtBetweenAndStatusNot(
            Long doctorId,
            LocalDateTime start,
            LocalDateTime end,
            String status
    );

    @Query("""
        select count(a) from Appointment a
        where a.status <> 'CANCELLED' and a.scheduledAt > :start and a.scheduledAt < :end
          and (a.doctor.id = :doctor or a.patient.id = :patient)
        """)
    long countConflicts(@Param("doctor") Long doctorId, @Param("patient") Long patientId,
                        @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("""
        select count(a) > 0 from Appointment a where a.patient.id = :patient
          and a.status <> 'CANCELLED' and a.scheduledAt >= :start and a.scheduledAt < :end
        """)
    boolean hasPatientBooking(@Param("patient") Long patientId,
                              @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
