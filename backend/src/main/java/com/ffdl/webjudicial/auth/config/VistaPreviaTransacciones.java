package com.ffdl.webjudicial.auth.config;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AutorizacionEfectiva;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.sql.SQLException;
import org.hibernate.Session;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.TransactionDefinition;

@Configuration
public class VistaPreviaTransacciones {
    @Bean
    JpaTransactionManager transactionManager(EntityManagerFactory factory) {
        var manager = new JpaTransactionManager() {
            @Override public void afterPropertiesSet() {
                super.afterPropertiesSet();
                // Spring obtiene el dialecto del EMF durante afterPropertiesSet; instalar despues.
                setJpaDialect(new HibernateJpaDialect() {
                    @Override public Object beginTransaction(EntityManager em, TransactionDefinition definition) throws SQLException {
                        boolean preview = AutorizacionEfectiva.vistaPrevia() != null;
                        // Tambien protege catalogos y llamadas directas a servicios/repositorios.
                        if (preview && !definition.isReadOnly()) throw AccesoExpedientes.denegado();
                        Object data = super.beginTransaction(em, definition);
                        if (preview) em.unwrap(Session.class).doWork(connection -> {
                            try (var statement = connection.createStatement()) {
                                statement.execute("SET TRANSACTION READ ONLY");
                            }
                        });
                        return data;
                    }
                });
            }
        };
        manager.setEntityManagerFactory(factory);
        manager.setValidateExistingTransaction(true);
        return manager;
    }
}
