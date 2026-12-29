package com.nexamind.analytics.domain;

import java.math.BigDecimal;

public record Usage(long questions, long inputTokens, long outputTokens, BigDecimal estimatedCost) {}
