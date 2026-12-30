package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.exception.AppException;

import com.hospital.hospitalmis.entity.Patient;
import com.hospital.hospitalmis.entity.UserAccount;
import com.hospital.hospitalmis.repository.PatientRepository;
import com.hospital.hospitalmis.repository.UserAccountRepository;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class PatientService {

    private final PatientRepository patientRepository;
    private final UserAccountRepository userAccountRepository;
    public PatientService(
        PatientRepository patientRepository,
        UserAccountRepository userAccountRepository) {
        this.patientRepository = patientRepository;
        this.userAccountRepository = userAccountRepository;
    }

    //Lấy bệnh nhân chưa xóa mềm
    public List<Patient> getAll() {
        return patientRepository.findByIsDeletedFalse();
    }


    public Optional<Patient> getById(Long id) {
        return patientRepository.findByIdAndIsDeletedFalse(id);
    }
    public Patient create(Patient p) {
        // sau này anh có thể tự sinh patientCode nếu null
        return patientRepository.save(p);
    }

    public Patient update(Long id, Patient data) {
        return patientRepository.findByIdAndIsDeletedFalse(id)
                .map(p -> {
                    p.setFullName(data.getFullName());
                    p.setDateOfBirth(data.getDateOfBirth());
                    p.setGender(data.getGender());
                    p.setPhone(data.getPhone());
                    p.setIdNumber(data.getIdNumber());
                    p.setAddress(data.getAddress());
                    return patientRepository.save(p);
                })
                .orElseThrow(() -> new AppException(404, "Patient not found"));
    }

    @Transactional
    public void delete(Long id) {

        //1.Xóa mềm bệnh nhân
        Patient patient = patientRepository
                .findByIdAndIsDeletedFalse(id)
                .orElseThrow(()-> new AppException(404, "Patient not found"));
        patient.setIsDeleted(true);
        patientRepository.save(patient);

        //2. Vô hiệu hóa tài khoản
        List<UserAccount> userAccounts = userAccountRepository.findByPatientId(id);
        for(UserAccount u : userAccounts){
            u.setIsActive(false);
            u.setActivationPending(false);
            userAccountRepository.revokeAllSessions(u.getId());
        }
        userAccountRepository.saveAll(userAccounts);
    }
}
