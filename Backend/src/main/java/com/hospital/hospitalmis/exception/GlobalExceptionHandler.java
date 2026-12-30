package com.hospital.hospitalmis.exception;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.dto.exception.ErrorResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.security.access.AccessDeniedException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ErrorResponse> handleAppException(AppException ex) {
        ErrorResponse error = new ErrorResponse(ex.getErrorCode(), ex.getMessage());
        return ResponseEntity.status(ex.getErrorCode()).body(error);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(
            AccessDeniedException ex) {

        ErrorResponse error = new ErrorResponse(
                403,
                "Bạn không có quyền thực hiện chức năng này");

        return ResponseEntity.status(403).body(error);
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> invalidRequest(
            org.springframework.web.bind.MethodArgumentNotValidException ex) {
        var field = ex.getBindingResult().getFieldError();
        return error(400, field == null ? "Dữ liệu không hợp lệ." : field.getDefaultMessage());
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> malformedRequest(Exception ex) {
        return error(400, "Dữ liệu hoặc tham số không đúng định dạng.");
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ErrorResponse> unauthenticated(Exception ex) {
        return error(401, "Bạn cần đăng nhập.");
    }

    @ExceptionHandler({org.springframework.dao.DataIntegrityViolationException.class,
            org.springframework.dao.ConcurrencyFailureException.class})
    public ResponseEntity<ErrorResponse> conflict(Exception ex) {
        return error(409, "Dữ liệu bị trùng hoặc đã thay đổi. Hãy kiểm tra lại trước khi tiếp tục.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        if (ex instanceof org.springframework.web.ErrorResponse web && web.getStatusCode().is4xxClientError()) {
            int status = web.getStatusCode().value();
            return ResponseEntity.status(status).headers(web.getHeaders())
                    .body(new ErrorResponse(status, "Yêu cầu không hợp lệ hoặc không được hỗ trợ."));
        }
        org.slf4j.LoggerFactory.getLogger(getClass()).error("Lỗi xử lý yêu cầu", ex);
        return error(500, "Lỗi hệ thống. Vui lòng thử lại sau.");
    }

    private ResponseEntity<ErrorResponse> error(int status, String message) {
        return ResponseEntity.status(status).body(new ErrorResponse(status, message));
    }
}
