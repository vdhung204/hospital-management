package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.invoice.InvoiceLineRequest;
import com.hospital.hospitalmis.dto.invoice.ServiceUsageItem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class BillingLedger {
    private final NamedParameterJdbcTemplate db;

    public BillingLedger(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    public record Visit(long encounterId, long patientId, String patientCode, String patientName,
                        LocalDate dateOfBirth, String phone, String departmentName, String doctorName,
                        LocalDateTime visitDate, String paymentStatus, BigDecimal netAmount,
                        BigDecimal paid, int missingLines) {}
    public record Results(List<Visit> items, boolean hasNext) {}

    // Dùng chung nguồn chi phí cho tra cứu, lập hóa đơn và kiểm tra trước khi xuất thuốc.
    private static final String SOURCES = """
        WITH visits AS (
            SELECT e.id, e.patient_id, e.visit_date, e.department_id, e.doctor_id,
                   p.patient_code, p.full_name, p.date_of_birth, p.phone
            FROM encounter e JOIN patient p ON p.id=e.patient_id
            WHERE e.status='COMPLETED' AND e.is_deleted=0 AND p.is_deleted=0
        """;
    private static final String CHARGES = """
        ), expected AS (
            SELECT v.id AS visit, 'CONSULT' AS kind, v.id AS src, 1 AS qty,
                (SELECT id FROM service_item WHERE service_type='CONSULT' AND is_deleted=0
                 ORDER BY (code='CONS_OPD') DESC,id LIMIT 1) AS service
            FROM visits v
            UNION ALL
            SELECT v.id, CASE c.item_type WHEN 'LAB_TEST' THEN 'LAB' WHEN 'IMG_PROC' THEN 'IMG' ELSE 'UNKNOWN' END,
                   c.id, 1, IF(c.status='DONE',c.service_item_id,NULL)
            FROM visits v JOIN clinical_order o ON o.encounter_id=v.id
            JOIN clinical_order_item c ON c.clinical_order_id=o.id
            WHERE COALESCE(c.status,'') <> 'CANCELLED'
            UNION ALL
            SELECT v.id,'DRUG',pi.id,pi.quantity,d.service_item_id
            FROM visits v JOIN prescription r ON r.encounter_id=v.id
            JOIN prescription_item pi ON pi.prescription_id=r.id LEFT JOIN drug d ON d.id=pi.drug_id
            WHERE r.status IN ('ACTIVE','DONE')
        ), bills AS (
            SELECT i.id,i.encounter_id AS visit,i.patient_id,i.status,i.net_amount,i.discount
            FROM visits v JOIN invoice i ON i.encounter_id=v.id WHERE i.status <> 'CANCELLED'
        ), posted AS (
            SELECT b.visit,b.id AS bill,l.id,l.source_type AS kind,l.source_id AS src,
                   l.service_item_id AS service,l.quantity AS qty,l.patient_amount
            FROM bills b JOIN invoice_line l ON l.invoice_id=b.id
        ), coverage AS (
            SELECT x.*, COUNT(l.id) AS copies,
                MAX(CASE WHEN l.id IS NOT NULL AND (l.qty<>x.qty OR l.service<>x.service) THEN 1 ELSE 0 END) AS mismatch
            FROM expected x LEFT JOIN posted l ON l.visit=x.visit AND l.kind=x.kind AND l.src=x.src
            GROUP BY x.visit,x.kind,x.src,x.qty,x.service
        )
        """;

    // Tổng hợp từng nhóm độc lập để khoản thu không bị nhân lên theo số dòng hóa đơn.
    private static final String SUMMARY = """
        , charges AS (
            SELECT visit,SUM(copies=0) AS missing, SUM(copies) AS matched,
                   MAX(service IS NULL OR qty IS NULL OR qty<=0 OR kind='UNKNOWN' OR copies>1 OR mismatch=1) AS invalid
            FROM coverage GROUP BY visit
        ), payments AS (
            SELECT b.id, SUM(t.amount) AS paid, MIN(t.amount) AS smallest
            FROM bills b JOIN payment t ON t.invoice_id=b.id GROUP BY b.id
        ), amounts AS (
            SELECT bill, COUNT(*) AS n, SUM(patient_amount) AS due FROM posted GROUP BY bill
        ), totals AS (
            SELECT b.visit,SUM(b.net_amount) AS net,SUM(COALESCE(t.paid,0)) AS paid,
                   SUM(COALESCE(a.n,0)) AS n, MIN(b.status='PAID') AS settled,
                   MAX(b.patient_id<>v.patient_id OR b.net_amount<0 OR COALESCE(t.smallest,1)<=0
                       OR a.n IS NULL OR b.net_amount<>a.due-COALESCE(b.discount,0)
                       OR b.status NOT IN ('PAID','DRAFT','PARTIAL')
                       OR (b.status='PAID' AND COALESCE(t.paid,0)<>b.net_amount)
                       OR (b.status='PARTIAL' AND (COALESCE(t.paid,0)<=0 OR t.paid>=b.net_amount))
                       OR (b.status='DRAFT' AND COALESCE(t.paid,0)<>0)) AS invalid
            FROM bills b JOIN visits v ON v.id=b.visit LEFT JOIN payments t ON t.id=b.id
            LEFT JOIN amounts a ON a.bill=b.id GROUP BY b.visit
        ), summary AS (
            SELECT v.*,d.name AS department,s.full_name AS doctor,COALESCE(t.net,0) AS net,
                   COALESCE(t.paid,0) AS paid,c.missing,
                   CASE WHEN c.invalid OR t.invalid OR COALESCE(t.n,0)<>c.matched THEN 'REVIEW'
                        WHEN t.visit IS NULL THEN IF(EXISTS(SELECT 1 FROM invoice i WHERE i.encounter_id=v.id),
                                                     'CANCELLED','NOT_INVOICED')
                        WHEN c.missing>0 THEN 'INCOMPLETE'
                        WHEN t.settled THEN 'PAID'
                        WHEN t.paid>0 THEN 'PARTIAL' ELSE 'DRAFT' END AS state
            FROM visits v JOIN charges c ON c.visit=v.id LEFT JOIN totals t ON t.visit=v.id
            LEFT JOIN department d ON d.id=v.department_id LEFT JOIN staff s ON s.id=v.doctor_id
        )
        """;

    public Results search(String keyword, LocalDate date, String status, Long encounterId, int page, int size) {
        if (page<0 || size<1 || size>50 || keyword.length()>100 || (encounterId!=null && encounterId<1)
                || !Set.of("","UNPAID","NOT_INVOICED","PARTIAL","PAID","DRAFT","CANCELLED","INCOMPLETE","REVIEW").contains(status)) {
            throw new AppException(400, "Bộ lọc thanh toán không hợp lệ.");
        }
        String filter = "";
        var args = new MapSqlParameterSource();
        if (encounterId != null) {
            filter += " AND e.id=:id ";
            args.addValue("id", encounterId);
        }
        if (date != null) {
            filter += " AND e.visit_date>=:start AND e.visit_date<:end ";
            args.addValue("start",Timestamp.valueOf(date.atStartOfDay()))
                .addValue("end",Timestamp.valueOf(date.plusDays(1).atStartOfDay()));
        }
        if (!keyword.isBlank()) {
            filter += " AND (LOCATE(:q,p.patient_code)>0 OR LOCATE(:q,p.full_name)>0 OR LOCATE(:q,p.phone)>0) ";
            args.addValue("q",keyword.strip());
        }
        String where = "";
        if ("UNPAID".equals(status)) where = " WHERE state IN ('NOT_INVOICED','DRAFT','PARTIAL','INCOMPLETE') ";
        else if (!status.isEmpty()) {
            where = " WHERE state=:state ";
            args.addValue("state",status);
        }
        args.addValue("limit",size+1).addValue("offset",(long)page*size);
        var rows = db.query(SOURCES+filter+CHARGES+SUMMARY+" SELECT * FROM summary "+where+
                " ORDER BY visit_date DESC,id DESC LIMIT :limit OFFSET :offset", args,
            (rs,i) -> new Visit(rs.getLong("id"),rs.getLong("patient_id"),rs.getString("patient_code"),
                rs.getString("full_name"),rs.getObject("date_of_birth",LocalDate.class),rs.getString("phone"),
                rs.getString("department"),rs.getString("doctor"),rs.getTimestamp("visit_date").toLocalDateTime(),
                rs.getString("state"),rs.getBigDecimal("net"),rs.getBigDecimal("paid"),rs.getInt("missing")));
        return new Results(rows.stream().limit(size).toList(),rows.size()>size);
    }

    public Visit visit(long id) {
        return search("",null,"",id,0,1).items().stream().findFirst()
                .orElseThrow(() -> new AppException(409,"Chỉ thanh toán cho lượt khám đã hoàn thành và còn hiệu lực."));
    }

    public List<ServiceUsageItem> preview(long id) {
        String sql = SOURCES + " AND e.id=:id " + CHARGES + """
            SELECT c.*,s.code,s.name,l.bill
            FROM coverage c LEFT JOIN service_item s ON s.id=c.service
            LEFT JOIN posted l ON l.visit=c.visit AND l.kind=c.kind AND l.src=c.src
            ORDER BY c.kind,c.src
            """;
        return db.query(sql,new MapSqlParameterSource("id", id),(rs,i) -> {
            var item = new ServiceUsageItem();
            item.setGroup(rs.getString("kind"));
            item.setSourceType(rs.getString("kind"));
            item.setSourceId(rs.getLong("src"));
            item.setQuantity(rs.getInt("qty"));
            item.setServiceItemId(rs.getObject("service",Long.class));
            item.setServiceItemCode(rs.getString("code"));
            item.setServiceItemName(rs.getString("name"));
            item.setDescription(rs.getString("name"));
            item.setBilled(rs.getInt("copies")>0);
            item.setInvoiceId(rs.getObject("bill", Long.class));
            return item;
        });
    }

    public List<InvoiceLineRequest> outstanding(long id) {
        var state = visit(id);
        if ("REVIEW".equals(state.paymentStatus()))
            throw new AppException(409,"Kiểm tra kết quả chỉ định, dịch vụ tính phí và các dòng hóa đơn trước khi lập.");
        return db.query(SOURCES+" AND e.id=:id "+CHARGES+" SELECT * FROM coverage WHERE copies=0 ORDER BY kind,src",
                new MapSqlParameterSource("id",id),(rs,i) -> {
                    var line = new InvoiceLineRequest();
                    line.setServiceItemId(rs.getLong("service"));
                    line.setQuantity(rs.getInt("qty"));
                    line.setSourceType(rs.getString("kind"));
                    line.setSourceId(rs.getLong("src"));
                    return line;
                });
    }

    public Set<Long> paidVisits(List<Long> ids) {
        if (ids.isEmpty()) return Set.of();
        return Set.copyOf(db.queryForList(SOURCES+" AND e.id IN (:ids) "+CHARGES+SUMMARY+" SELECT id FROM summary "+
                " WHERE state='PAID'", new MapSqlParameterSource("ids",ids),
                // Map only encounter IDs for pharmacy, without exposing billing details.
                Long.class));
    }

    public void requirePaid(long encounterId) {
        if (!"PAID".equals(visit(encounterId).paymentStatus()))
            throw new AppException(409,"Chưa thể cấp thuốc. Cần lập đủ các khoản và thanh toán hết viện phí của lượt khám.");
    }
}
