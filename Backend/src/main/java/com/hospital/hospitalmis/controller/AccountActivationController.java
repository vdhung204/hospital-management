package com.hospital.hospitalmis.controller;

import com.hospital.hospitalmis.dto.auth.ActivateAccountRequest;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.service.AccountActivationService;
import com.hospital.hospitalmis.service.AccountActivationService.IssuedCode;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AccountActivationController {

    private final AccountActivationService activationService;

    public AccountActivationController(
            AccountActivationService activationService) {

        this.activationService = activationService;
    }

    @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    @PostMapping("/patients/{patientId}/activation-code")
    public ResponseEntity<IssuedCode> issueCode(
            @PathVariable Long patientId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        activationService.issueForPatient(patientId));
    }

    @PostMapping("/auth/activate")
    public ResponseEntity<String> activate(
            @RequestBody ActivateAccountRequest request) {

        boolean success = activationService.activateAccount(request);

        if (!success) {

            throw new AppException(
                    400,
                    "Thông tin kích hoạt không hợp lệ "
                            + "hoặc mã đã hết hạn!");
        }

        return ResponseEntity.ok(
                "Kích hoạt tài khoản thành công!");
    }
}
