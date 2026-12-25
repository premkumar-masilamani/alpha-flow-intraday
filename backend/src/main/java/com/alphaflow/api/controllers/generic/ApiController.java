package com.alphaflow.api.controllers.generic;

import static java.util.Optional.ofNullable;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.valueOf;

import com.alphaflow.api.dtos.ApiErrorResponse;
import com.alphaflow.api.dtos.ApiInfoResponse;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Slf4j
@Hidden
public class ApiController implements ErrorController {

  @RequestMapping("/")
  public ApiInfoResponse index() {
    return new ApiInfoResponse(
        "Alpha Flow Application", "0.1.0", "/swagger-ui/index.html", "/v3/api-docs");
  }

  @RequestMapping("/error")
  public ApiErrorResponse handleError(HttpServletRequest request) {
    Integer status = (Integer) request.getAttribute("jakarta.servlet.error.status_code");
    Throwable exception = (Throwable) request.getAttribute("jakarta.servlet.error.exception");
    String path = (String) request.getAttribute("jakarta.servlet.error.request_uri");

    log.error(
        "Handling error status {} for path {}. Exception: {}",
        status,
        path,
        exception != null ? exception.getMessage() : "None");

    HttpStatus httpStatus = valueOf(ofNullable(status).orElse(INTERNAL_SERVER_ERROR.value()));
    return new ApiErrorResponse(
        httpStatus.value(),
        httpStatus.getReasonPhrase(),
        httpStatus.getReasonPhrase(),
        path != null ? path : "",
        Instant.now().toString());
  }
}
