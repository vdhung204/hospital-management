package com.hospital.hospitalmis.dto.invoice;

import java.math.BigDecimal;
import jakarta.validation.constraints.*;

public class PaymentCreateRequest {

    @NotNull(message = "Thiếu số tiền.")
    @Positive(message = "Số tiền phải lớn hơn 0.")
    @Digits(integer = 13, fraction = 2, message = "Số tiền vượt giới hạn hoặc có quá hai chữ số thập phân.")
    private BigDecimal amount;
    @NotNull(message = "Thiếu phương thức thanh toán.")
    @Pattern(regexp = "CASH|TRANSFER|CARD", message = "Phương thức thanh toán không hợp lệ.")
    private String method;
    @NotBlank(message = "Thiếu mã giao dịch.")
    @Size(max = 100, message = "Mã giao dịch tối đa 100 ký tự.")
    private String refNumber;

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getRefNumber() { return refNumber; }
    public void setRefNumber(String refNumber) { this.refNumber = refNumber; }
}
