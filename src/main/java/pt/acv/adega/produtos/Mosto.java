package pt.acv.adega.produtos;

import jakarta.persistence.*;
import pt.acv.adega.common.BaseEntity;
import pt.acv.adega.fichas.Casta;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.Talha;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Ficha de Mosto (produto 2.1). NAO e criada manualmente: resulta do processo
 * de Moagem (Fase 3), que a preenche automaticamente para cada talha/cuba cheia.
 * Guarda a localizacao (talha ou deposito), o volume, a casta e a rastreabilidade
 * de origem (moagem / vindima / uva).
 */
@Entity
@Table(name = "mosto")
public class Mosto extends BaseEntity {

    public static final String PREFIXO = "MST";

    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal litros = BigDecimal.ZERO;

    /** Casta principal (a primeira do lote); ver {@link #castas} para o conjunto. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "casta_id")
    private Casta casta;

    /** Todas as castas do mosto/vinho (pode ser um lote de várias castas). */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "mosto_casta",
            joinColumns = @JoinColumn(name = "mosto_id"),
            inverseJoinColumns = @JoinColumn(name = "casta_id"))
    private List<Casta> castas = new ArrayList<>();

    /** Localizacao: um mosto esta numa talha OU num deposito/cuba. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "talha_id")
    private Talha talha;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "deposito_id")
    private Deposito deposito;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoMosto estado = EstadoMosto.EM_FERMENTACAO;

    /** Descricao legivel da origem (ex.: "Moagem MOA-000001 · Vindima VDM-000001"). */
    @Column(length = 300)
    private String origemDescricao;

    /** Id do processo de moagem que o gerou (para reverter em caso de reabertura). */
    @Column(name = "origem_moagem_id")
    private Long origemMoagemId;

    /** Id do movimento de entrada externo que o gerou (para reverter). */
    @Column(name = "origem_movimento_id")
    private Long origemMovimentoId;

    private LocalDateTime dataProducao;

    /** Codigo do lote (Fase 4.6) a que este vinho/mosto pertence. */
    @Column(length = 20)
    private String loteCodigo;

    /**
     * Nome do vinho (denormalizado) para agrupar de forma uniforme os vinhos a
     * granel: vem do planeamento (via moagem) ou do lote construido (Fase 6).
     * Quando nulo, o nome deriva do planeamento de origem.
     */
    @Column(length = 160)
    private String vinhoNome;

    public String getVinhoNome() { return vinhoNome; }
    public void setVinhoNome(String vinhoNome) { this.vinhoNome = vinhoNome; }

    /** Álcool provável (% vol.) vindo da moagem (por enchimento). */
    @Column(name = "alcool_provavel", precision = 5, scale = 2)
    private BigDecimal alcoolProvavel;

    public BigDecimal getAlcoolProvavel() { return alcoolProvavel; }
    public void setAlcoolProvavel(BigDecimal alcoolProvavel) { this.alcoolProvavel = alcoolProvavel; }

    /** Massa volúmica (g/L) vinda da moagem (por enchimento). */
    @Column(name = "massa_volumica", precision = 8, scale = 2)
    private BigDecimal massaVolumica;

    public BigDecimal getMassaVolumica() { return massaVolumica; }
    public void setMassaVolumica(BigDecimal massaVolumica) { this.massaVolumica = massaVolumica; }

    /** pH vindo da moagem (por enchimento). */
    @Column(name = "ph", precision = 4, scale = 2)
    private BigDecimal ph;

    public BigDecimal getPh() { return ph; }
    public void setPh(BigDecimal ph) { this.ph = ph; }

    /** Temperatura (ºC) a que o pH foi lido, vinda da moagem (por enchimento). */
    @Column(name = "temperatura", precision = 5, scale = 2)
    private BigDecimal temperatura;

    public BigDecimal getTemperatura() { return temperatura; }
    public void setTemperatura(BigDecimal temperatura) { this.temperatura = temperatura; }

    /** Enchimento da moagem que originou esta ficha (para corrigir os valores depois de fechar). */
    @Column(name = "origem_enchimento_id")
    private Long origemEnchimentoId;

    public Long getOrigemEnchimentoId() { return origemEnchimentoId; }
    public void setOrigemEnchimentoId(Long origemEnchimentoId) { this.origemEnchimentoId = origemEnchimentoId; }

    /** Certificacao (Fase 5.5) do vinho a granel. */
    @Column(nullable = false)
    private boolean certificado = false;

    // Formato ISO: sem isto o campo de data do formulario aparecia vazio e a validade perdia-se ao gravar.

    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)

    private java.time.LocalDate validadeCertificacao;

    /** Processo de certificacao que o certificou (ex.: CER-000001). */
    @Column(name = "certificacao_codigo", length = 20)
    private String certificacaoCodigo;

    public String getCertificacaoCodigo() { return certificacaoCodigo; }
    public void setCertificacaoCodigo(String certificacaoCodigo) { this.certificacaoCodigo = certificacaoCodigo; }

    /** "certificado até 30/06/2027 (CER-000001)", ou null se nao estiver certificado. */
    @Transient
    public String getCertificacaoTexto() {
        if (!certificado) return null;
        StringBuilder s = new StringBuilder("certificado");
        if (validadeCertificacao != null) {
            s.append(" até ").append(validadeCertificacao.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        }
        if (certificacaoCodigo != null) s.append(" (").append(certificacaoCodigo).append(')');
        return s.toString();
    }

    public String getLoteCodigo() { return loteCodigo; }
    public void setLoteCodigo(String loteCodigo) { this.loteCodigo = loteCodigo; }

    public boolean isCertificado() { return certificado; }
    public void setCertificado(boolean certificado) { this.certificado = certificado; }

    public java.time.LocalDate getValidadeCertificacao() { return validadeCertificacao; }
    public void setValidadeCertificacao(java.time.LocalDate validadeCertificacao) { this.validadeCertificacao = validadeCertificacao; }

    public BigDecimal getLitros() { return litros; }
    public void setLitros(BigDecimal litros) { this.litros = litros; }

    public Casta getCasta() { return casta; }
    public void setCasta(Casta casta) { this.casta = casta; }

    public List<Casta> getCastas() { return castas; }
    public void setCastas(List<Casta> castas) { this.castas = castas; }

    /** Nomes das castas juntos; cai na casta principal se a lista estiver vazia. */
    @Transient
    public String getCastasDescricao() {
        if (castas != null && !castas.isEmpty()) {
            return castas.stream().map(Casta::getNome).collect(Collectors.joining(", "));
        }
        return casta != null ? casta.getNome() : "—";
    }

    public Talha getTalha() { return talha; }
    public void setTalha(Talha talha) { this.talha = talha; }

    public Deposito getDeposito() { return deposito; }
    public void setDeposito(Deposito deposito) { this.deposito = deposito; }

    public EstadoMosto getEstado() { return estado; }
    public void setEstado(EstadoMosto estado) { this.estado = estado; }

    public String getOrigemDescricao() { return origemDescricao; }
    public void setOrigemDescricao(String origemDescricao) { this.origemDescricao = origemDescricao; }

    public Long getOrigemMoagemId() { return origemMoagemId; }
    public void setOrigemMoagemId(Long origemMoagemId) { this.origemMoagemId = origemMoagemId; }

    public Long getOrigemMovimentoId() { return origemMovimentoId; }
    public void setOrigemMovimentoId(Long origemMovimentoId) { this.origemMovimentoId = origemMovimentoId; }

    public LocalDateTime getDataProducao() { return dataProducao; }
    public void setDataProducao(LocalDateTime dataProducao) { this.dataProducao = dataProducao; }

    /**
     * O vinho de um recipiente: a ficha mais antiga que ainda tem litros, ou
     * seja o primeiro vinho que la' entrou depois de ter ficado vazio. E' com
     * esse nome que fica o que la' se juntar (atestos), ate' esvaziar.
     */
    public static Mosto primeiroComLitros(java.util.List<Mosto> fichas) {
        Mosto melhor = null;
        for (Mosto m : fichas) {
            if (m.getLitros() == null || m.getLitros().signum() <= 0) continue;
            if (melhor == null || antes(m, melhor)) melhor = m;
        }
        return melhor;
    }

    private static boolean antes(Mosto a, Mosto b) {
        java.time.LocalDateTime da = a.getDataProducao() != null ? a.getDataProducao() : a.getDataCriacao();
        java.time.LocalDateTime db = b.getDataProducao() != null ? b.getDataProducao() : b.getDataCriacao();
        if (da != null && db != null && !da.equals(db)) return da.isBefore(db);
        return a.getId() != null && b.getId() != null && a.getId() < b.getId();
    }

    /** Identificacao da talha/deposito onde o mosto se encontra. */
    @Transient
    public String getLocalizacao() {
        if (talha != null) return "Talha " + talha.getIdentificacao();
        if (deposito != null) return "Depósito " + deposito.getIdentificacao();
        return "—";
    }

    /**
     * Adega ou armazem onde o mosto esta, pelo recipiente que o guarda. E' por
     * aqui que os mapas de existencias se filtram por local.
     */
    @Transient
    public String getLocalNome() {
        if (talha != null && talha.getAdega() != null) return "Adega " + talha.getAdega().getNome();
        if (deposito != null) return deposito.getLocalizacao();
        return "—";
    }

    /** Ano da ficha, para os mapas de existencias se filtrarem por ano. */
    @Transient
    public Integer getAno() {
        return dataProducao != null ? dataProducao.getYear() : null;
    }
}
