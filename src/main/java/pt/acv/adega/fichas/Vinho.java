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

    // ----- Classificacao: como este nome de vinho e' usado (ver ClassificacaoVinho) -----

    @Column(name = "uso_producao", nullable = false)
    private boolean usoProducao;

    @Column(name = "uso_certificacao", nullable = false)
    private boolean usoCertificacao;

    @Column(name = "uso_comercializacao", nullable = false)
    private boolean usoComercializacao;

    @Column(name = "uso_white_label", nullable = false)
    private boolean usoWhiteLabel;

    @Column(name = "uso_amansar", nullable = false)
    private boolean usoAmansar;

    public boolean isUsoProducao() { return usoProducao; }
    public void setUsoProducao(boolean v) { this.usoProducao = v; }
    public boolean isUsoCertificacao() { return usoCertificacao; }
    public void setUsoCertificacao(boolean v) { this.usoCertificacao = v; }
    public boolean isUsoComercializacao() { return usoComercializacao; }
    public void setUsoComercializacao(boolean v) { this.usoComercializacao = v; }
    public boolean isUsoWhiteLabel() { return usoWhiteLabel; }
    public void setUsoWhiteLabel(boolean v) { this.usoWhiteLabel = v; }
    public boolean isUsoAmansar() { return usoAmansar; }
    public void setUsoAmansar(boolean v) { this.usoAmansar = v; }

    public boolean tem(ClassificacaoVinho c) {
        return switch (c) {
            case PRODUCAO -> usoProducao;
            case CERTIFICACAO -> usoCertificacao;
            case COMERCIALIZACAO -> usoComercializacao;
            case WHITE_LABEL -> usoWhiteLabel;
            case AMANSAR -> usoAmansar;
        };
    }

    public void definir(ClassificacaoVinho c, boolean v) {
        switch (c) {
            case PRODUCAO -> usoProducao = v;
            case CERTIFICACAO -> usoCertificacao = v;
            case COMERCIALIZACAO -> usoComercializacao = v;
            case WHITE_LABEL -> usoWhiteLabel = v;
            case AMANSAR -> usoAmansar = v;
        }
    }

    /** Classificacoes escolhidas, pela ordem a)..e). */
    @Transient
    public java.util.List<ClassificacaoVinho> getClassificacoes() {
        java.util.List<ClassificacaoVinho> out = new java.util.ArrayList<>();
        for (ClassificacaoVinho c : ClassificacaoVinho.values()) if (tem(c)) out.add(c);
        return out;
    }

    /**
     * Mensagem de erro se a combinacao nao for permitida, ou null se estiver
     * bem: a), b) e c) juntam-se; d) so' com a); e) sozinha.
     */
    @Transient
    public String getErroClassificacao() { return ClassificacaoVinho.erro(getClassificacoes()); }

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
