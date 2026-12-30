package com.hospital.hospitalmis.repository;

import com.hospital.hospitalmis.entity.Staff;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StaffRepository extends JpaRepository<Staff, Long> {

    List<Staff> findByIsDeletedFalse();

    // Tìm theo ID và chưa xóa
    Optional<Staff> findByIdAndIsDeletedFalse(Long id);
    @Query("SELECT s FROM Staff s WHERE " +
            "s.staffType = 'DOCTOR' " +
            "AND (:deptId IS NULL OR s.department.id = :deptId) " +
            "AND s.isDeleted = false AND s.isActive = true AND s.user.isActive = true") // Nhớ check isDeleted nếu đã thêm cột này
    List<Staff> findDoctorsByDepartment(@Param("deptId") Long deptId);
    Optional<Staff> findByUser_Id(Long userId);
    @Query("select coalesce(max(s.id), 0) from Staff s")
    Long findMaxId();
    boolean existsByPhone(String phone);
    boolean existsByEmail(String email);
    boolean existsByIdNumber(String idNumber);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select x from Staff x where x.id = :id and x.isDeleted = false and x.staffType = 'DOCTOR' and x.isActive = true and x.user.isActive = true")
    Optional<Staff> lockActiveDoctor(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Query("select x from Staff x where x.id = :id and x.isDeleted = false and x.staffType = 'DOCTOR' and x.isActive = true and x.user.isActive = true")
    Optional<Staff> findActiveDoctor(@org.springframework.data.repository.query.Param("id") Long id);
}
