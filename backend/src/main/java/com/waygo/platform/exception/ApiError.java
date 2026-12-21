package com.waygo.platform.exception;

import java.util.List;
import java.util.Map;

public final class ApiError extends RuntimeException {
  private final int status;
  private final String code;
  private final List<Map<String, String>> fieldErrors;

  public ApiError(int status, String code, String message) {
    this(status, code, message, List.of());
  }

  public ApiError(int status, String code, String message, List<Map<String, String>> errors) {
    super(message);
    this.status = status;
    this.code = code;
    this.fieldErrors = errors;
  }

  public int status() {
    return status;
  }

  public String code() {
    return code;
  }

  public List<Map<String, String>> fieldErrors() {
    return fieldErrors;
  }
}
