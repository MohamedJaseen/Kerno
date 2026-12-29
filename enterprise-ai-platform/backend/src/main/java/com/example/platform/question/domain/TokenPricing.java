package com.example.platform.question.domain;

import java.math.BigDecimal;

public record TokenPricing(BigDecimal inputPerMillion, BigDecimal outputPerMillion) {
    public TokenPricing {
        if (inputPerMillion.signum() < 0 || outputPerMillion.signum() < 0) {
            throw new IllegalArgumentException("Token rates must be nonnegative");
        }
    }

    public BigDecimal estimate(int input, int output) {
        if (input < 0 || output < 0) throw new IllegalArgumentException("Invalid token counts");
        return inputPerMillion.multiply(BigDecimal.valueOf(input))
            .add(outputPerMillion.multiply(BigDecimal.valueOf(output))).movePointLeft(6);
    }
}
