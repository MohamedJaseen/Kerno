package com.nexamind.analytics.infrastructure;

import com.nexamind.analytics.application.port.out.UsageLedger;
import com.nexamind.analytics.domain.Usage;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import java.math.BigDecimal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcUsageLedger implements UsageLedger {
    private final JdbcClient sql;

    JdbcUsageLedger(JdbcClient sql) { this.sql = sql; }

    @Override
    public void record(Scope scope, int input, int output, BigDecimal cost) {
        sql.sql("""
            INSERT INTO usage_records(organization_id,user_id,operation,input_tokens,output_tokens,estimated_cost)
            VALUES (?,?,'QUESTION',?,?,?)
            """).params(scope.organizationId(), scope.userId(), input, output, cost).update();
    }

    @Override
    public Usage totals(Scope scope) {
        return sql.sql("""
            SELECT count(*) questions,coalesce(sum(input_tokens),0) input_tokens,
                   coalesce(sum(output_tokens),0) output_tokens,coalesce(sum(estimated_cost),0) estimated_cost
            FROM usage_records WHERE operation='QUESTION' AND organization_id=? AND user_id=?
            """).params(scope.organizationId(), scope.userId()).query(Usage.class).single();
    }
}
