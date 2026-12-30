INSERT INTO department(id,code,name,is_deleted) VALUES (26,'OPD','Test OPD',0);
INSERT INTO user_account(id,username,password_hash,is_active,activation_pending)
SELECT 26,'doctor_test',password_hash,1,0 FROM user_account WHERE id=25;
INSERT INTO staff(id,user_id,staff_code,full_name,staff_type,department_id,is_active,is_deleted)
VALUES (26,26,'D26','Doctor 26','DOCTOR',26,1,0);
INSERT INTO appointment(id,patient_id,doctor_id,department_id,scheduled_at,status)
VALUES (26,25,26,26,DATE(UTC_TIMESTAMP()+INTERVAL 7 HOUR)+INTERVAL 8 HOUR,'SCHEDULED');
