package com.alphaflow.api.exceptions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.api.controllers.generic.GlobalExceptionHandler;
import com.alphaflow.api.dtos.ApiErrorResponse;
import com.alphaflow.common.exceptions.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;

class GlobalExceptionHandlerTest {

  @Test
  void testHandleNotFound() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getRequestURI()).thenReturn("/api/tickers/INVALID");

    GlobalExceptionHandler handler = new GlobalExceptionHandler();
    ResponseEntity<ApiErrorResponse> response =
        handler.handleNotFound(new ResourceNotFoundException("Not found message"), request);

    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    ApiErrorResponse body = response.getBody();
    assertNotNull(body);
    assertEquals(404, body.status());
    assertEquals("Not Found", body.error());
    assertEquals("Not found message", body.message());
    assertEquals("/api/tickers/INVALID", body.path());
    assertNotNull(body.timestamp());
  }

  @Test
  void testHandleBadRequest() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getRequestURI()).thenReturn("/api/tickers/AAPL/data");

    GlobalExceptionHandler handler = new GlobalExceptionHandler();
    ResponseEntity<ApiErrorResponse> response =
        handler.handleBadRequest(new IllegalArgumentException("Bad request message"), request);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    ApiErrorResponse body = response.getBody();
    assertNotNull(body);
    assertEquals(400, body.status());
    assertEquals("Bad Request", body.error());
    assertEquals("Bad request message", body.message());
    assertEquals("/api/tickers/AAPL/data", body.path());
    assertNotNull(body.timestamp());
  }

  @Test
  void testHandleBadRequestNullMessage() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getRequestURI()).thenReturn("/api/tickers/AAPL/data");

    GlobalExceptionHandler handler = new GlobalExceptionHandler();
    ResponseEntity<ApiErrorResponse> response =
        handler.handleBadRequest(new IllegalArgumentException((String) null), request);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    ApiErrorResponse body = response.getBody();
    assertNotNull(body);
    assertEquals("Bad Request", body.message());
  }

  @Test
  void testHandleMissingParams() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getRequestURI()).thenReturn("/api/tickers/AAPL/data");

    GlobalExceptionHandler handler = new GlobalExceptionHandler();
    MissingServletRequestParameterException ex =
        new MissingServletRequestParameterException("timeframe", "Timeframe");

    ResponseEntity<ApiErrorResponse> response = handler.handleMissingParams(ex, request);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    ApiErrorResponse body = response.getBody();
    assertNotNull(body);
    assertEquals(400, body.status());
    assertEquals("Bad Request", body.error());
    assertEquals("/api/tickers/AAPL/data", body.path());
    assertNotNull(body.timestamp());
  }
}
