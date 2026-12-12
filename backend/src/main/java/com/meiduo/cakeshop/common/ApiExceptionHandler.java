package com.meiduo.cakeshop.common;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> invalidRequest(MethodArgumentNotValidException exception) {
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .collect(java.util.stream.Collectors.toMap(
                        error -> error.getField(),
                        error -> error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage(),
                        (first, ignored) -> first));
        return ResponseEntity.badRequest().body(new ApiResponse<>("VALIDATION_ERROR", "请检查填写内容", errors));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> badCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiResponse<>("INVALID_CREDENTIALS", "手机号或密码不正确，或账号已被停用", null));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> conflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiResponse<>("CONFLICT", "数据重复或仍被其他记录引用，请刷新后重试", null));
    }

    @ExceptionHandler(org.springframework.dao.TransientDataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> concurrentUpdate(){return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiResponse<>("CONCURRENT_UPDATE","数据正在被其他操作修改，请重试",null));}

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> largeUpload(){return ResponseEntity.badRequest().body(new ApiResponse<>("UPLOAD_TOO_LARGE","图片不能超过10 MB",null));}

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> malformed(){return ResponseEntity.badRequest().body(new ApiResponse<>("INVALID_REQUEST","请求格式不正确，请检查日期、时间和数值",null));}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> businessError(ResponseStatusException exception) {
        var status = HttpStatus.valueOf(exception.getStatusCode().value());
        String code = status.is4xxClientError() ? status.name() : "INTERNAL_ERROR";
        return ResponseEntity.status(status).body(new ApiResponse<>(code, exception.getReason(), null));
    }
}
