package pt.acv.adega.fichas;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import pt.acv.adega.common.BaseEntity;

/**
 * Ficha de Contentor de Garrafas - recipiente fisico onde ficam as garrafas do
 * vinho engarrafado (produto acabado). Tem uma capacidade em garrafas de um
 * formato (borgonhesa/bordalesa) e fica num armazem ou numa adega.
 *
 * Guarda tambem a ocupacao atual: quantas garrafas tem, de que vinho engarrafado
 * (por id + nome legivel) e se essas garrafas ja foram rotuladas (Fase 7). Isto
 * permite: (a) registar stock inicial de uma adega a meio; (b) o engarrafamento
 * colocar garrafas por contentor; (c) o comercial ver as garrafas disponiveis
 * por vinho em cada armazem/adega.
 */
@Entity
@Table(name = "contentor_garrafas")
public class ContentorGarrafas extends BaseEntity {

    public static final String PREFIXO = "CTG";

    @NotBlank
    @Column(nullable = false, length = 120)
    private String nome;

    /** Antigo formato fixo (Bordalesa/Borgonhesa). So' para os dados antigos — ver {@link #formato}. */
    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(length = 12)
    private TipoGarrafa tipoGarrafa;

    /**
     * Vinhos (da tabela) com que as garrafas deste contentor podem ser
     * rotuladas, alem do proprio (ex.: nomes white label). Guardado como
     * "|Nome Tipo Ano|Outro|" para a tabela de vinhos o poder atualizar.
     */
    @Column(name = "vinhos_rotulagem", length = 2000)
    private String vinhosRotulagem;

    public String getVinhosRotulagem() { return vinhosRotulagem; }
    public void setVinhosRotulagem(String vinhosRotulagem) { this.vinhosRotulagem = vinhosRotulagem; }

    @Transient
    public java.util.List<String> getListaVinhosRotulagem() {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (vinhosRotulagem == null) return out;
        for (String n : vinhosRotulagem.split("\\|")) if (!n.isBlank()) out.add(n);
        return out;
    }

    public void definirVinhosRotulagem(java.util.Collection<String> nomes) {
        java.util.List<String> limpos = new java.util.ArrayList<>();
        if (nomes != null) for (String n : nomes) if (n != null && !n.isBlank() && !limpos.contains(n.trim())) limpos.add(n.trim());
        this.vinhosRotulagem = limpos.isEmpty() ? null : "|" + String.join("|", limpos) + "|";
    }

    /** Formato de garrafa, da tabela de formatos (Fichas → Formatos de garrafa). */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "formato_garrafa_id")
    private FormatoGarrafa formato;

    public FormatoGarrafa getFormato() { return formato; }
    public void setFormato(FormatoGarrafa formato) { this.formato = formato; }

    /** Nome do formato para mostrar (o da tabela; nos antigos, o fixo). */
    @Transient
    public String getFormatoNome() {
        if (formato != null) return formato.getRotulo();
        return tipoGarrafa != null ? tipoGarrafa.getDescricao() : "—";
    }

    /** Capacidade em numero de garrafas. */
    @Column(nullable = false)
    private int capacidadeGarrafas;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "armazem_id")
    private Armazem armazem;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "adega_id")
    private Adega adega;

    /** Garrafas atualmente dentro do contentor. */
    @Column(nullable = false)
    private int garrafasAtuais = 0;

    /** Id do vinho engarrafado que ocupa o contentor (produto 2.5), se algum. */
    @Column(name = "vinho_engarrafado_id")
    private Long vinhoEngarrafadoId;

    /** Nome legivel do vinho que ocupa o contentor. */
    @Column(length = 160)
    private String vinhoNome;

    /** As garrafas neste contentor ja foram rotuladas (Fase 7). */
    @Column(nullable = false)
    private boolean rotulado = false;

    // ----- Certificacao -----

    /** As unidades que estao aqui dentro estao certificadas. */
    @Column(nullable = false)
    private boolean certificado = false;

    /** Ate quando e' que a certificacao e' valida. */
    // Formato ISO: sem isto o campo de data do formulario aparecia vazio e a validade perdia-se ao gravar.
    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
    private java.time.LocalDate validadeCertificacao;

    /**
     * Codigo do processo de certificacao de onde isto veio. Quando esta
     * preenchido, a ficha mostra que a certificacao foi feita no processo e
     * nao a mao.
     */
    @Column(name = "certificacao_codigo", length = 20)
    private String certificacaoCodigo;

    /** PDF do certificado (do processo, ou anexado a mao na ficha). */
    @Lob
    @Column(name = "certificado_pdf", length = org.hibernate.Length.LONG32) // LONGBLOB no MySQL
    private byte[] certificadoPdf;

    @Column(length = 200)
    private String certificadoPdfNome;

    @Column(length = 100)
    private String certificadoPdfTipo;


    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public TipoGarrafa getTipoGarrafa() { return tipoGarrafa; }
    public void setTipoGarrafa(TipoGarrafa tipoGarrafa) { this.tipoGarrafa = tipoGarrafa; }

    public int getCapacidadeGarrafas() { return capacidadeGarrafas; }
    public void setCapacidadeGarrafas(int capacidadeGarrafas) { this.capacidadeGarrafas = capacidadeGarrafas; }

    public Armazem getArmazem() { return armazem; }
    public void setArmazem(Armazem armazem) { this.armazem = armazem; }

    public Adega getAdega() { return adega; }
    public void setAdega(Adega adega) { this.adega = adega; }

    public int getGarrafasAtuais() { return garrafasAtuais; }
    public void setGarrafasAtuais(int garrafasAtuais) { this.garrafasAtuais = garrafasAtuais; }

    public Long getVinhoEngarrafadoId() { return vinhoEngarrafadoId; }
    public void setVinhoEngarrafadoId(Long vinhoEngarrafadoId) { this.vinhoEngarrafadoId = vinhoEngarrafadoId; }

    public String getVinhoNome() { return vinhoNome; }
    public void setVinhoNome(String vinhoNome) { this.vinhoNome = vinhoNome; }

    public boolean isRotulado() { return rotulado; }
    public void setRotulado(boolean rotulado) { this.rotulado = rotulado; }

    /** Identificacao do local (armazem ou adega) onde o contentor se encontra. */
    @Transient
    public String getLocalizacao() {
        if (armazem != null) return "Armazém " + armazem.getNome();
        if (adega != null) return "Adega " + adega.getNome();
        return "—";
    }

    @Transient
    public boolean isVazio() { return garrafasAtuais <= 0; }

    /** Espaco livre (garrafas) ainda disponivel no contentor. */
    @Transient
    public int getEspacoLivre() {
        int livre = capacidadeGarrafas - garrafasAtuais;
        return Math.max(livre, 0);
    }

    /** Máximo fixo do formato (borgonhesa/bordalesa) deste contentor. */
    @Transient
    public int getMaximoFormato() {
        if (formato != null) return formato.getMaximoGarrafas();
        return tipoGarrafa != null ? tipoGarrafa.getMaximoGarrafas() : 0;
    }

    /** Quantas garrafas faltam para chegar ao máximo (0 se já está no máximo ou acima). */
    @Transient
    public int getFaltamParaMaximo() {
        return Math.max(0, capacidadeGarrafas - garrafasAtuais);
    }

    /** True quando o contentor tem mais garrafas do que o seu máximo (permitido, mas avisado). */
    @Transient
    public boolean isAcimaDoMaximo() {
        return capacidadeGarrafas > 0 && garrafasAtuais > capacidadeGarrafas;
    }

    /** Garrafas a mais para além do máximo (0 se dentro do máximo). */
    @Transient
    public int getExcedente() {
        return Math.max(0, garrafasAtuais - capacidadeGarrafas);
    }

    /** Desde quando tem esta certificacao (fecho da certificacao ou transferencia do vinho). */
    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
    @Column(name = "certificacao_desde")
    private java.time.LocalDate certificacaoDesde;

    public java.time.LocalDate getCertificacaoDesde() { return certificacaoDesde; }
    public void setCertificacaoDesde(java.time.LocalDate certificacaoDesde) { this.certificacaoDesde = certificacaoDesde; }

    public boolean isCertificado() { return certificado; }
    public void setCertificado(boolean certificado) { this.certificado = certificado; }

    public java.time.LocalDate getValidadeCertificacao() { return validadeCertificacao; }
    public void setValidadeCertificacao(java.time.LocalDate validadeCertificacao) { this.validadeCertificacao = validadeCertificacao; }

    public String getCertificacaoCodigo() { return certificacaoCodigo; }
    public void setCertificacaoCodigo(String certificacaoCodigo) { this.certificacaoCodigo = certificacaoCodigo; }

    public byte[] getCertificadoPdf() { return certificadoPdf; }
    public void setCertificadoPdf(byte[] certificadoPdf) { this.certificadoPdf = certificadoPdf; }

    public String getCertificadoPdfNome() { return certificadoPdfNome; }
    public void setCertificadoPdfNome(String certificadoPdfNome) { this.certificadoPdfNome = certificadoPdfNome; }

    public String getCertificadoPdfTipo() { return certificadoPdfTipo; }
    public void setCertificadoPdfTipo(String certificadoPdfTipo) { this.certificadoPdfTipo = certificadoPdfTipo; }

    @Transient
    public boolean isTemCertificadoPdf() { return certificadoPdf != null && certificadoPdf.length > 0; }

    /** A certificacao veio do processo (Fase 5) e nao foi escrita a mao. */
    @Transient
    public boolean isCertificadoPeloProcesso() {
        return certificacaoCodigo != null && !certificacaoCodigo.isBlank();
    }

    /** A validade ja passou. */
    @Transient
    public boolean isCertificacaoExpirada() {
        return certificado && validadeCertificacao != null
                && validadeCertificacao.isBefore(java.time.LocalDate.now());
    }
}
