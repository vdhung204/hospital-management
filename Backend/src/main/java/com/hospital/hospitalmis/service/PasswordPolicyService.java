package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.exception.AppException;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

@Service
public class PasswordPolicyService {

    private static final int MIN_LENGTH = 15;

    private static final int MAX_BYTES = 72;

    public void validate(String password) {

        if (password == null || password.isBlank()) {
            throw new AppException(
                400,
                "Mật khẩu không được để trống!"
            );
        }

        if (password.codePointCount(0, password.length())
                < MIN_LENGTH) {

            throw new AppException(
                400,
                "Mật khẩu phải có ít nhất 15 ký tự!"
            );
        }

        if (password.getBytes(StandardCharsets.UTF_8).length
                > MAX_BYTES) {

            throw new AppException(
                400,
                "Mật khẩu vượt quá giới hạn 72 byte!"
            );
        }
    }
}