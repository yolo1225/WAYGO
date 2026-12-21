package com.waygo.platform.web;

import com.waygo.platform.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
  @ExceptionHandler(ApiError.class)
  public ResponseEntity<Map<String, Object>> apiError(ApiError error, HttpServletRequest request) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", error.code());
    body.put("message", error.getMessage());
    body.put("requestId", request.getAttribute("waygo.requestId"));
    if (!error.fieldErrors().isEmpty()) body.put("fieldErrors", error.fieldErrors());
    return ResponseEntity.status(error.status()).body(body);
  }

  @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
  public ResponseEntity<Map<String, Object>> validation(
      Exception error, HttpServletRequest request) {
    String message = "请求字段格式无效";
    String field = "request";
    if (error instanceof MethodArgumentNotValidException validation
        && !validation.getBindingResult().getFieldErrors().isEmpty()) {
      var detail = validation.getBindingResult().getFieldErrors().getFirst();
      field = detail.getField();
      message = detail.getDefaultMessage() == null ? message : detail.getDefaultMessage();
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", "VALIDATION_FAILED");
    body.put("message", message);
    body.put("requestId", request.getAttribute("waygo.requestId"));
    body.put("fieldErrors", List.of(Map.of("field", field, "message", message)));
    return ResponseEntity.badRequest().body(body);
  }
}
