package com.ffdl.webjudicial.support;

import java.sql.Connection;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SpringSqlSchemaInitializationTests {
    @Test
    void preservesTheTriggerFunctionAsOneSpringSqlStatement() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute(anyString())).thenReturn(false);
        when(statement.getMoreResults()).thenReturn(false);
        when(statement.getUpdateCount()).thenReturn(-1);

        ScriptUtils.executeSqlScript(connection, new ClassPathResource("test-db/schema.sql"));

        ArgumentCaptor<String> statements = ArgumentCaptor.forClass(String.class);
        verify(statement, atLeastOnce()).execute(statements.capture());
        assertThat(statements.getAllValues()).anySatisfy(sql -> assertThat(sql)
                .startsWith("CREATE FUNCTION public.legacy_disposicion_evento_inmutable()")
                .contains("RAISE EXCEPTION", "END;"));
    }
}
