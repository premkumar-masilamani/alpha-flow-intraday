package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.*;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.RateLimiterConfig;
import com.alphaflow.engine.downloaders.RateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class AngelOneAuthManagerTest {

  private HttpServer server;
  private AngelOneConfig config;
  private AngelOneTotpGenerator angelOneTotpGenerator;
  private ObjectMapper objectMapper;
  private AngelOneAuthManager authManager;

  @BeforeEach
  void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress(0), 0);
    server.start();

    int port = server.getAddress().getPort();
    config = new AngelOneConfig();
    config.setLoginUrl(
        "http://localhost:" + port + "/rest/auth/angelbroking/user/v1/loginByPassword");
    config.setApiKey("test-api-key");
    config.setClientCode("test-client-code");
    config.setPassword("test-mpin");
    config.setTotpKey("JBSWY3DPEHPK3PXP");

    angelOneTotpGenerator = new AngelOneTotpGenerator();
    objectMapper = new ObjectMapper();
    AngelOneNetworkHelper networkHelper = new AngelOneNetworkHelper();
    RateLimiterConfig rateLimiterConfig = RateLimiterConfig.builder().delayMilliseconds(0L).build();
    RateLimiter rateLimiter = new RateLimiter(rateLimiterConfig);
    authManager =
        new AngelOneAuthManager(
            config,
            angelOneTotpGenerator,
            objectMapper,
            networkHelper,
            rateLimiter,
            RestClient.builder());
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void testLoginSuccessAndCache() {
    String successResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": {
            "jwtToken": "mock-jwt-token-12345",
            "refreshToken": "mock-refresh-token",
            "feedToken": "mock-feed-token"
          }
        }
        """;

    server.createContext(
        "/rest/auth/angelbroking/user/v1/loginByPassword",
        exchange -> {
          assertNotNull(exchange.getRequestHeaders().getFirst("X-MACaddress"));
          assertNotNull(exchange.getRequestHeaders().getFirst("X-ClientLocalIP"));
          assertNotNull(exchange.getRequestHeaders().getFirst("X-ClientPublicIP"));
          assertEquals("test-api-key", exchange.getRequestHeaders().getFirst("X-PrivateKey"));
          assertEquals("USER", exchange.getRequestHeaders().getFirst("X-UserType"));
          assertEquals("WEB", exchange.getRequestHeaders().getFirst("X-SourceID"));

          byte[] bytes = successResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    boolean loggedIn = authManager.login();
    assertTrue(loggedIn);
    assertEquals("mock-jwt-token-12345", authManager.getValidJwtToken());
    assertEquals("mock-feed-token", authManager.getFeedToken());

    // Second call should return cached token without server hit
    assertEquals("mock-jwt-token-12345", authManager.getValidJwtToken());

    // Invalidate
    authManager.invalidateSession();
    // After invalidation, calling getValidJwtToken logs in again
    assertEquals("mock-jwt-token-12345", authManager.getValidJwtToken());
  }

  @Test
  void testLoginFailureStatusFalse() {
    String failResponse =
        """
        {
          "status": false,
          "message": "Invalid credentials",
          "errorcode": "AB1001",
          "data": null
        }
        """;

    server.createContext(
        "/rest/auth/angelbroking/user/v1/loginByPassword",
        exchange -> {
          byte[] bytes = failResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    assertFalse(authManager.login());
    assertNull(authManager.getValidJwtToken());
  }

  @Test
  void testLoginHttpErrorStatus() {
    server.createContext(
        "/rest/auth/angelbroking/user/v1/loginByPassword",
        exchange -> {
          byte[] bytes = "Internal Server Error".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(500, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    assertFalse(authManager.login());
    assertNull(authManager.getValidJwtToken());
  }

  @Test
  void testLoginConnectionRefused() {
    server.stop(0);
    assertFalse(authManager.login());
    assertNull(authManager.getValidJwtToken());
  }
}
