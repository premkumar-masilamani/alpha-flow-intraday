package com.alphaflow.engine.downloaders.angelone.dtos;

import java.util.List;
import java.util.Map;

public record AngelOneQuoteRequest(String mode, Map<String, List<String>> exchangeTokens) {}
