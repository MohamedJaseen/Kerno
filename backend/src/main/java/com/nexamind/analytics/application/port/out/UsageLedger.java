package com.nexamind.analytics.application.port.out;

import com.nexamind.analytics.domain.Usage;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import java.math.BigDecimal;

public interface UsageLedger {
    void record(Scope scope, int input, int output, BigDecimal cost);
    Usage totals(Scope scope);
}
