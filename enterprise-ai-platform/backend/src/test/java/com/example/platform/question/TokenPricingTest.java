package com.example.platform.question;

import static org.assertj.core.api.Assertions.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import com.example.platform.question.domain.TokenPricing;

class TokenPricingTest {
    @Test
    void usesExactDecimalRatesAndRejectsNegativeUsage() {
        var prices = new TokenPricing(new BigDecimal("1.25"), new BigDecimal("2.50"));
        assertThat(prices.estimate(4, 2)).isEqualByComparingTo("0.000010");
        assertThat(prices.estimate(0, 0)).isZero();
        assertThatThrownBy(() -> prices.estimate(4, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
