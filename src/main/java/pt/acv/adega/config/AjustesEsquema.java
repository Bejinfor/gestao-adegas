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
        // Os PDFs foram criados como TINYBLOB (255 bytes): nenhum PDF real cabia
        // e a gravacao falhava. LONGBLOB guarda os ficheiros todos.
        String[][] pdfs = {
                {"analise_vinho", "analise_pdf"},
                {"contentor_garrafas", "certificado_pdf"},
                {"contentor_bag_in_box", "certificado_pdf"},
                {"processo_certificacao", "certificado_pdf"},
                {"processo_movimento_mosto", "da_pdf"},
                {"processo_movimento_vinho", "da_pdf"},
        };
        for (String[] tc : pdfs) {
            ajustar(tc[0] + "." + tc[1] + " -> LONGBLOB",
                    "ALTER TABLE " + tc[0] + " MODIFY " + tc[1] + " LONGBLOB NULL");
        }
        // A certificacao de engarrafado passou a ter varios contentores: as descricoes cresceram.
        ajustar("processo_certificacao.contentor_descricao -> VARCHAR(2000)",
                "ALTER TABLE processo_certificacao MODIFY contentor_descricao VARCHAR(2000) NULL");
        ajustar("processo_certificacao.itens_descricao -> VARCHAR(2000)",
                "ALTER TABLE processo_certificacao MODIFY itens_descricao VARCHAR(2000) NULL");
        // A fase do produto na certificacao passou a ter Mosto; a coluna pode ser enum('GRANEL','ENGARRAFADO').
        ajustar("processo_certificacao.alvo -> VARCHAR(20)",
                "ALTER TABLE processo_certificacao MODIFY alvo VARCHAR(20) NOT NULL");
        // O formato de garrafa passou para uma tabela; a coluna antiga deixa de ser obrigatoria.
        ajustar("contentor_garrafas.tipo_garrafa -> VARCHAR(12) NULL",
                "ALTER TABLE contentor_garrafas MODIFY tipo_garrafa VARCHAR(12) NULL");
        // O tipo de vinho passou a ter Palhete e Rosado; a coluna pode ser enum('BRANCO','TINTO','ESPUMANTE').
        ajustar("planeamento_vinho.tipo_vinho -> VARCHAR(20)",
                "ALTER TABLE planeamento_vinho MODIFY tipo_vinho VARCHAR(20) NULL");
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
