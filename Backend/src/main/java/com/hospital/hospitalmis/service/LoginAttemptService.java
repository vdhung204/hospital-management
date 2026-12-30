package com.hospital.hospitalmis.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hospital.hospitalmis.dto.auth.LoginRequest;
import com.hospital.hospitalmis.entity.UserAccount;
import com.hospital.hospitalmis.repository.UserAccountRepository;
import com.hospital.hospitalmis.security.CustomUserDetails;

@Service
public class LoginAttemptService {

    private final UserAccountRepository accounts;
    private final AuthenticationManager manager;

    public LoginAttemptService(
            UserAccountRepository accounts,
            AuthenticationManager manager) {

        this.accounts = accounts;
        this.manager = manager;
    }

    @Transactional
    public Optional<CustomUserDetails> authenticate(LoginRequest req) {
        String username = req.getUsername();
        String password = req.getPassword();

        if (username == null
                || username.isBlank()
                || password == null
                || password.isBlank()) {
            return Optional.empty();
        }

        UserAccount user = accounts.findByUsernameForUpdate(username)
                .orElse(null);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (user != null &&
                user.isLoginTemporarilyLocked(now)) {
            return Optional.empty();
        }

        try {
            var auth = manager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(username, password));

            CustomUserDetails details = (CustomUserDetails) auth.getPrincipal();
            if (user == null
                    || !user.getId().equals(details.getUserId())) {

                return Optional.empty();
            }

            user.clearLoginFailures();

            return Optional.of(details);
        } catch (BadCredentialsException ex) {

            if (user != null
                    && Boolean.TRUE.equals(user.getIsActive())) {

                user.recordLoginFailure(now);
            }

            return Optional.empty();

        } catch (AccountStatusException ex) {

            return Optional.empty();
        }
    }
}