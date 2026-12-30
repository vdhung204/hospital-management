package com.hospital.hospitalmis.dto.auth;

import com.hospital.hospitalmis.dto.patient.PatientCreateRequest;

public class PatientRegisterRequest extends PatientCreateRequest {

    private String username;
    private String password;


    // getters/setters
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

}
