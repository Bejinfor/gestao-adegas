package pt.acv.adega.fichas;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import pt.acv.adega.common.BaseEntity;
import pt.acv.adega.planeamento.TipoVinho;

/**
 * Ficha de Vinho (VNH): nome + tipo + ano. E' a lista de onde se escolhe o
 * vinho em todos os ecras, para acabar com a confusao dos nomes escritos a mao.
 *
 * <p>A {@link #getDesignacao() designacao} ("Reserva Tinto 2024") e' o texto
 * que fica guardado nas outras tabelas (mostos, contentores, processos...) —
 * e' por ele que a aplicacao agrupa o vinho. Mudar o nome, o tipo ou o ano de
 * um vinho atualiza esse texto em todas elas (ver VinhoService).
 */
@Entity
@Table(name = "vinho")
public class Vinho extends BaseEntity {

    public static final String PREFIXO = "VNH";

    @NotBlank(message = "O nome do vinho é obrigatório.")
    @Column(nullable = false, length = 120)
    private String nome;

    /** Pode faltar nos vinhos convertidos de nomes antigos ("por completar"). */
    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(length = 20)
    private TipoVinho tipo;

    /** Ano de produção (ex.: 2024). Pode faltar nos vinhos convertidos. */
    private Integer ano;

    /** Nome + tipo + ano, tal como fica escrito nos outros registos. Unico. */
    @Column(nullable = false, length = 160, unique = true)
    private String designacao;

    /** Nome original de onde o vinho foi convertido (so' para conferir). */
    @Column(name = "nome_original", length = 160)
    private String nomeOriginal;

    /** Junta nome, tipo e ano: "Reserva" + Tinto + 2024 -> "Reserva Tinto 2024". */
    public static String designar(String nome, TipoVinho tipo, Integer ano) {
        StringBuilder s = new StringBuilder(nome == null ? "" : nome.trim().replaceAll("\\s+", " "));
        if (tipo != null) s.append(' ').append(tipo.getDescricao());
        if (ano != null) s.append(' ').append(ano);
        return s.toString().trim();
    }

    /** Recalcula a designacao a partir dos tres campos. */
    public void atualizarDesignacao() { this.designacao = designar(nome, tipo, ano); }

    /** Falta o tipo ou o ano (vinho convertido de um nome antigo incompleto). */
    @Transient
    public boolean isPorCompletar() { return tipo == null || ano == null; }

    /** Para as listas de escolha: "Reserva — Tinto — 2024". */
    @Transient
    public String getRotulo() {
        return nome + " — " + (tipo != null ? tipo.getDescricao() : "tipo?") + " — " + (ano != null ? ano : "ano?");
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public TipoVinho getTipo() { return tipo; }
    public void setTipo(TipoVinho tipo) { this.tipo = tipo; }

    public Integer getAno() { return ano; }
    public void setAno(Integer ano) { this.ano = ano; }

    public String getDesignacao() { return designacao; }
    public void setDesignacao(String designacao) { this.designacao = designacao; }

    public String getNomeOriginal() { return nomeOriginal; }
    public void setNomeOriginal(String nomeOriginal) { this.nomeOriginal = nomeOriginal; }
}
