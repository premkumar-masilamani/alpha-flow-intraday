package com.alphaflow.api.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.api.controllers.generic.ApiController;
import com.alphaflow.api.dtos.ApiErrorResponse;
import com.alphaflow.api.dtos.ApiInfoResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ApiControllerTest {

  @Test
  void testIndex() {
    ApiController controller = new ApiController();
    ApiInfoResponse res = controller.index();

    assertEquals("Alpha Flow Application", res.name());
    assertEquals("0.1.0", res.version());
  }

  @Test
  void testHandleErrorWithException() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getAttribute("jakarta.servlet.error.status_code")).thenReturn(404);
    when(request.getAttribute("jakarta.servlet.error.exception"))
        .thenReturn(new RuntimeException("Oops"));
    when(request.getAttribute("jakarta.servlet.error.request_uri")).thenReturn("/api/unknown");

    ApiController controller = new ApiController();
    ApiErrorResponse res = controller.handleError(request);

    assertEquals(404, res.status());
    assertEquals("Not Found", res.error());
    assertEquals("Not Found", res.message());
    assertEquals("/api/unknown", res.path());
    assertNotNull(res.timestamp());
  }

  @Test
  void testHandleErrorDefaults() {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getAttribute("jakarta.servlet.error.status_code")).thenReturn(null);
    when(request.getAttribute("jakarta.servlet.error.exception")).thenReturn(null);
    when(request.getAttribute("jakarta.servlet.error.request_uri")).thenReturn(null);

    ApiController controller = new ApiController();
    ApiErrorResponse res = controller.handleError(request);

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), res.status());
    assertEquals("Internal Server Error", res.error());
    assertEquals("", res.path());
  }
}
