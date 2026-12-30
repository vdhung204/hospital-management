package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.patient.PatientCreateRequest;
import com.hospital.hospitalmis.entity.Patient;
import com.hospital.hospitalmis.entity.Role;
import com.hospital.hospitalmis.entity.UserAccount;
import com.hospital.hospitalmis.repository.PatientRepository;
import com.hospital.hospitalmis.repository.RoleRepository;
import com.hospital.hospitalmis.repository.UserAccountRepository;

import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatientRegistrationService {

    private final PatientRepository patientRepository;
    private final UserAccountRepository userAccountRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public PatientRegistrationService(
            PatientRepository patientRepository,
            UserAccountRepository userAccountRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder) {

        this.patientRepository = patientRepository;
        this.userAccountRepository = userAccountRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public Patient createPatient(PatientCreateRequest req) {

        validatePatient(req);

        Patient patient = new Patient();

        patient.setPatientCode(generateNewPatientCode());
        patient.setFullName(req.getFullName().trim());
        patient.setDateOfBirth(req.getDateOfBirth());
        patient.setGender(req.getGender());
        patient.setPhone(req.getPhone().trim());

        patient.setIdNumber(
                req.getIdNumber() == null || req.getIdNumber().isBlank()
                        ? null
                        : req.getIdNumber().trim());

        patient.setAddress(req.getAddress());
        patient.setIsDeleted(false);

        return patientRepository.save(patient);
    }

    @Transactional
    public Patient createPatientWithAccount(
            PatientCreateRequest req) {

        // 1. Tạo hồ sơ bệnh nhân
        Patient patient = createPatient(req);

        // 2. Lấy số điện thoại làm username
        String username = patient.getPhone();

        // 3. Kiểm tra username
        if (userAccountRepository
                .findByUsername(username)
                .isPresent()) {

            throw new AppException(
                    409,
                    "Tên đăng nhập đã tồn tại!");
        }

        // 4. Tìm role PATIENT
        Role patientRole = roleRepository
                .findByCode("PATIENT")
                .orElseThrow(() -> new AppException(
                        500,
                        "Chưa cấu hình vai trò PATIENT!"));

        // 5. Khởi tạo tài khoản
        UserAccount user = new UserAccount();

        user.setUsername(username);

        user.setPasswordHash(
                passwordEncoder.encode(generateRandomPassword()));

        user.setIsActive(false);
        user.setActivatedAt(null);
        user.setActivationPending(true);

        // 6. Liên kết tài khoản với hồ sơ
        user.setPatientId(patient.getId());

        // 7. Gán quyền
        user.getRoles().add(patientRole);

        // 8. Lưu tài khoản
        userAccountRepository.save(user);

        // 9. Trả về hồ sơ bệnh nhân
        return patient;
    }

    private void validatePatient(PatientCreateRequest req) {

        if (req == null) {
            throw new AppException(
                    400, "Thông tin bệnh nhân không hợp lệ!");
        }

        if (req.getFullName() == null
                || req.getFullName().isBlank()) {

            throw new AppException(
                    400, "Họ tên không được để trống!");
        }

        if (req.getPhone() == null
                || req.getPhone().isBlank()) {

            throw new AppException(
                    400, "Số điện thoại không được để trống!");
        }

        if (patientRepository.existsByPhone(
                req.getPhone().trim())) {

            throw new AppException(
                    409, "Số điện thoại đã tồn tại!");
        }

        if (req.getIdNumber() != null
                && !req.getIdNumber().isBlank()
                && patientRepository.existsByIdNumber(
                        req.getIdNumber().trim())) {

            throw new AppException(
                    409, "CCCD/CMND đã tồn tại!");
        }
    }

    private String generateNewPatientCode() {

        Long maxId = patientRepository.findMaxId();

        long next = maxId == null ? 1L : maxId + 1;

        return String.format("P%04d", next);
    }

    private String generateRandomPassword() {

        byte[] bytes = new byte[32];

        SECURE_RANDOM.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }
}