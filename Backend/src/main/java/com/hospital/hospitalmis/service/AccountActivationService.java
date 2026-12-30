package com.hospital.hospitalmis.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.AccountActivation;
import com.hospital.hospitalmis.entity.UserAccount;
import com.hospital.hospitalmis.repository.AccountActivationRepository;
import com.hospital.hospitalmis.repository.PatientRepository;
import com.hospital.hospitalmis.repository.UserAccountRepository;

import com.hospital.hospitalmis.dto.auth.ActivateAccountRequest;

@Service
public class AccountActivationService {
    private final AccountActivationRepository activationRepository;
    private final UserAccountRepository userAccountRepository;
    private final PatientRepository patientRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final int MAX_FAILED_ATTEMPTS = 5;

    private static final int EXPIRATION_MINUTES = 15;

    public record IssuedCode(
            String username,
            String activationCode,
            LocalDateTime expiresAt) {
        @Override
        public String toString() {
            return "IssuedCode[redacted]";
        }
    }

    public AccountActivationService(
            AccountActivationRepository activationRepository,
            UserAccountRepository userAccountRepository,
            PatientRepository patientRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicyService passwordPolicyService) {

        this.activationRepository = activationRepository;
        this.userAccountRepository = userAccountRepository;
        this.patientRepository = patientRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
    }

    @Transactional
    public IssuedCode issueForPatient(Long patientId) {

        List<UserAccount> accounts = userAccountRepository
                .findPendingByPatientIdForUpdate(patientId);

        if (accounts.size() != 1) {
            throw new AppException(
                    409,
                    "Hồ sơ phải có đúng một tài khoản chờ kích hoạt.");
        }

        UserAccount user = accounts.get(0);

        validatePendingAccount(user);

        LocalDateTime now = LocalDateTime.now();

        revokeOldCodes(user.getId(), now);

        String rawCode = generateActivationCode();

        AccountActivation activation = new AccountActivation();

        activation.setUser(user);

        activation.setCodeHash(
                passwordEncoder.encode(rawCode));

        activation.setCreatedAt(now);

        activation.setExpiresAt(
                now.plusMinutes(EXPIRATION_MINUTES));

        activation.setFailedAttempts(0);

        activationRepository.save(activation);

        return new IssuedCode(
                user.getUsername(),
                rawCode,
                activation.getExpiresAt());
    }

    // Sinh mã kích hoạt
    private String generateActivationCode() {
        int number = SECURE_RANDOM.nextInt(100_000_000);
        return String.format(
                java.util.Locale.ROOT,
                "%08d",
                number);
    }

    // Kích hoạt tài khoản
    @Transactional
    public boolean activateAccount(ActivateAccountRequest req) {
        validateActivationRequest(req);

        // tim va khoa tai khoan
        UserAccount user = userAccountRepository.findByUsernameForUpdate(req.getUsername().trim())
                .orElse(null);
        if (user == null) {
            return false;
        }

        // kiem tra trang thai tai khoan
        if (!isPendingPatientAccount(user)) {
            return false;
        }

        // tim va khoa ma kich hoat
        AccountActivation activation = activationRepository
                .findFirstByUser_IdAndUsedAtIsNullAndRevokedAtIsNullOrderByIdDesc(user.getId())
                .orElse(null);
        if (activation == null) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now();

        // Kiem tra han su dung cua ma kich hoat
        if (!activation.getExpiresAt().isAfter(now)) {
            activation.setRevokedAt(now);
            activationRepository.save(activation);
            return false;
        }

        // kiem tra so lan nhap sai
        if (activation.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            activation.setRevokedAt(now);
            activationRepository.save(activation);
            return false;
        }

        // kiem tra ma kich hoat
        if (!passwordEncoder.matches(req.getActivationCode(), activation.getCodeHash())) {
            return handleFailedAttempt(activation, now);
        }
        // 8. Cập nhật mật khẩu
        user.setPasswordHash(
                passwordEncoder.encode(req.getNewPassword()));

        // 9. Kích hoạt tài khoản
        user.setIsActive(true);
        user.setActivationPending(false);
        user.setActivatedAt(now);

        // 10. Đánh dấu mã đã sử dụng
        activation.setUsedAt(now);

        // 11. Lưu dữ liệu
        userAccountRepository.save(user);

        activationRepository.save(activation);

        // 12. Trả kết quả
        return true;
    }

    // Kiểm tra dữ liệu đầu vào
    private void validateActivationRequest(
            ActivateAccountRequest req) {

        if (req == null) {
            throw new AppException(
                    400,
                    "Dữ liệu không hợp lệ!");
        }

        if (req.getUsername() == null
                || req.getUsername().isBlank()) {

            throw new AppException(
                    400,
                    "Vui lòng nhập tên đăng nhập!");
        }

        if (req.getActivationCode() == null
                || !req.getActivationCode()
                        .matches("[0-9]{8}")) {

            throw new AppException(
                    400,
                    "Mã kích hoạt phải gồm 8 chữ số!");
        }

        passwordPolicyService.validate(req.getNewPassword());

    }

    // kiểm tra điều kiện chung
    private boolean isPendingPatientAccount(UserAccount user) {

        if (user.getPatientId() == null) {
            return false;
        }

        if (!Boolean.FALSE.equals(user.getIsActive())) {
            return false;
        }

        if (!Boolean.TRUE.equals(user.getActivationPending())) {
            return false;
        }

        if (user.getActivatedAt() != null) {
            return false;
        }

        boolean isPatient = user.getRoles()
                .stream()
                .anyMatch(role -> "PATIENT".equals(role.getCode()));

        if (!isPatient) {
            return false;
        }

        return patientRepository
                .findByIdAndIsDeletedFalse(user.getPatientId())
                .isPresent();
    }

    // Kiểm tra tài khoản bệnh nhân hợp lệ
    private void validatePendingAccount(UserAccount user) {
        if (!isPendingPatientAccount(user)) {

            throw new AppException(
                    409,
                    "Tài khoản không đủ điều kiện cấp mã kích hoạt!");
        }
    }

    // Thu hồi mã kích hoạt cũ
    private void revokeOldCodes(Long userId, LocalDateTime now) {
        List<AccountActivation> oldCodes = activationRepository.findByUser_IdAndUsedAtIsNullAndRevokedAtIsNull(userId);

        for (AccountActivation activation : oldCodes) {
            activation.setRevokedAt(now);
        }

        activationRepository.saveAll(oldCodes);
    }

    // Khi nhập sai mã
    private boolean handleFailedAttempt(AccountActivation activation, LocalDateTime now) {
        int attempts = activation.getFailedAttempts() + 1;
        activation.setFailedAttempts(attempts);

        if (attempts >= MAX_FAILED_ATTEMPTS) {
            activation.setRevokedAt(now);
        }
        activationRepository.save(activation);

        return false;
    }
}
