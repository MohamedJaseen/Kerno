package com.example.platform.question;

import java.math.BigDecimal;
import com.example.platform.document.AuthorizedCorpus.Scope;

interface UsageLedger {
    record Usage(long questions, long inputTokens, long outputTokens, BigDecimal estimatedCost) {}
    void record(Scope scope, int input, int output, BigDecimal cost);
    Usage totals(Scope scope);
}
