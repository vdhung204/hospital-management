-- MySQL 8.4. Chạy trên schema hiện có sau khi đối soát. Không sửa bản ghi.
SELECT appointment_id, COUNT(*) AS n FROM encounter WHERE appointment_id IS NOT NULL
GROUP BY appointment_id HAVING COUNT(*) > 1;
SELECT doctor_id, scheduled_at, COUNT(*) AS n FROM appointment
WHERE status='SCHEDULED' AND doctor_id IS NOT NULL GROUP BY doctor_id,scheduled_at HAVING COUNT(*) > 1;
SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.statistics
 WHERE table_schema=DATABASE() AND table_name='encounter' AND index_name='uk_encounter_appointment'),
 'SELECT 1', 'ALTER TABLE encounter ADD UNIQUE INDEX uk_encounter_appointment (appointment_id)');
PREPARE idx FROM @ddl;
EXECUTE idx;
DEALLOCATE PREPARE idx;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.statistics
 WHERE table_schema=DATABASE() AND table_name='encounter' AND index_name='ix_encounter_queue'),
 'SELECT 1', 'ALTER TABLE encounter ADD INDEX ix_encounter_queue (department_id, visit_date, queue_number)');
PREPARE idx FROM @ddl;
EXECUTE idx;
DEALLOCATE PREPARE idx;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.statistics
 WHERE table_schema=DATABASE() AND table_name='appointment' AND index_name='uk_scheduled_doctor'),
 'SELECT 1', 'ALTER TABLE appointment ADD UNIQUE INDEX uk_scheduled_doctor (doctor_id, (CASE WHEN status = ''SCHEDULED'' THEN scheduled_at ELSE NULL END))');
PREPARE idx FROM @ddl;
EXECUTE idx;
DEALLOCATE PREPARE idx;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.statistics
 WHERE table_schema=DATABASE() AND table_name='appointment' AND index_name='ix_appointment_patient_time'),
 'SELECT 1', 'ALTER TABLE appointment ADD INDEX ix_appointment_patient_time (patient_id, scheduled_at)');
PREPARE idx FROM @ddl;
EXECUTE idx;
DEALLOCATE PREPARE idx;
