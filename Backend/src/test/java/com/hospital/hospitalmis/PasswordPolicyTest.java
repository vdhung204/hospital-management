package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.service.PasswordPolicyService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {
    private final PasswordPolicyService policy = new PasswordPolicyService();

    @Test void rejectsMissingBlankAndShortPasswords() {
        for (String value : new String[]{null, " ".repeat(15), "a".repeat(14)}) {
            assertEquals(400, assertThrows(AppException.class, () -> policy.validate(value)).getErrorCode());
        }
        assertDoesNotThrow(() -> policy.validate("a".repeat(15)));
    }

    @Test void limitsUtf8Bytes() {
        assertDoesNotThrow(() -> policy.validate("é".repeat(36)));
        assertThrows(AppException.class, () -> policy.validate("é".repeat(36) + "a"));
    }
}
