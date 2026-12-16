package pt.acv.adega.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * Pequenos acertos ao esquema que o "ddl-auto: update" nao faz sozinho (ele
 * cria colunas, mas nao altera as que ja existem). So' corre em MySQL; cada
 * acerto e' seguro de repetir e nao mexe nos dados.
 */
@Component
public class AjustesEsquema implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AjustesEsquema.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public AjustesEsquema(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        if (!isMySql()) return;
        // A fase da analise passou a aceitar "GARRAFA" (vinho engarrafado). O
        // Hibernate pode ter criado a coluna como enum('MOSTO','GRANEL').
        ajustar("analise_vinho.categoria -> VARCHAR(20)",
                "ALTER TABLE analise_vinho MODIFY categoria VARCHAR(20) NOT NULL");
    }

    private void ajustar(String nome, String sql) {
        try {
            jdbc.execute(sql);
            log.info("Esquema: {} (ok)", nome);
        } catch (Exception e) {
            log.warn("Esquema: {} falhou: {}", nome, e.getMessage());
        }
    }

    private boolean isMySql() {
        try (Connection c = dataSource.getConnection()) {
            return c.getMetaData().getDatabaseProductName().toLowerCase().contains("mysql");
        } catch (Exception e) {
            return false;
        }
    }
}
