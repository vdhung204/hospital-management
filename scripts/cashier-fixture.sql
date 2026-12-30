INSERT INTO role(id,code,name) VALUES(25,'RECEPTIONIST','Reception');
INSERT INTO user_account(id,username,password_hash,is_active,activation_pending)
VALUES (25,'cashier_test','$2b$12$id/iUt4pQTSQ67QZDplxbO90FKI/YrmUeZaAyQpHs6yka95quGnBG',1,0);
INSERT INTO user_role(user_id,role_id) VALUES(25,25);
INSERT INTO staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted)
VALUES(25,25,'C25','Test Cashier','RECEPTIONIST',1,0);
INSERT INTO patient(id,patient_code,full_name,is_deleted) VALUES(25,'P25','Test Patient',0);
INSERT INTO encounter(id,patient_id,visit_date,status,is_deleted) VALUES(25,25,NOW(),'COMPLETED',0);
INSERT INTO service_item(id,code,name,service_type,is_deleted) VALUES(25,'CONS_OPD','Checkup','CONSULT',0),(30,'D30','Test drug','DRUG',0);
INSERT INTO tariff(service_item_id,price,payer_type,effective_from) VALUES(25,80,'CASH',CURRENT_DATE),(30,10,'CASH',CURRENT_DATE);
INSERT INTO drug(id,code,name,service_item_id,is_deleted) VALUES(29,'D29','Test drug',30,0);
INSERT INTO drug_batch(id,drug_id,batch_number,expiry_date,quantity_on_hand,is_deleted) VALUES(29,29,'B29',CURRENT_DATE+INTERVAL 1 YEAR,10,0);
INSERT INTO prescription(id,encounter_id,created_at,status) VALUES(29,25,NOW(),'ACTIVE');
INSERT INTO prescription_item(id,prescription_id,drug_id,quantity) VALUES(29,29,29,2);
INSERT INTO role(id,code,name) VALUES(29,'PHARMACIST','Pharmacist');
INSERT INTO user_account(id,username,password_hash,is_active,activation_pending)
SELECT 29,'pharma_test',password_hash,1,0 FROM user_account WHERE id=25;
INSERT INTO user_role(user_id,role_id) VALUES(29,29);
INSERT INTO staff(id,user_id,staff_code,full_name,staff_type,is_active,is_deleted)
VALUES(29,29,'PH29','Test Pharmacy','PHARMACIST',1,0);
