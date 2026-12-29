package pt.acv.adega.processos.certificacao;

import jakarta.persistence.*;
import org.springframework.format.annotation.DateTimeFormat;
import pt.acv.adega.processos.Fase;
import pt.acv.adega.processos.Processo;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.VinhoEngarrafado;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pedido de certificacao (Fase 5.5 para vinho a granel; 6.4 para engarrafado).
 * Regista o pedido, a entidade (IVV/CVR), o resultado e a validade. Ao fechar
 * com resultado APROVADO, marca o produto como certificado.
 */
@Entity
@Table(name = "processo_certificacao")
public class ProcessoCertificacao extends Processo {

    public static final String PREFIXO = "CER";
    public static final Fase FASE = Fase.FASE_5;

    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private AlvoCertificacao alvo = AlvoCertificacao.GRANEL;

    /** Amostra enviada ao CVR/IVV (a granel): um dos mostos certificados. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "vinho_granel_id")
    private Mosto vinhoGranel;

    /** Amostra enviada ao CVR/IVV (engarrafado): um dos lotes certificados. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "engarrafado_id")
    private VinhoEngarrafado engarrafado;

    /** Ids de todos os itens certificados (mostos ou engarrafados), separados por vírgula. */
    @Column(length = 1000)
    private String itensIdsCsv;

    /** Descrição legível dos itens certificados. */
    @Column(length = 2000)
    private String itensDescricao;

    /**
     * Vinho engarrafado: contentores de garrafas / paletes bag-in-box marcados
     * para certificar neste processo, separados por virgula. O contentorId e'
     * o das amostras. Vazio nas certificacoes antigas (um so' contentor).
     */
    @Column(name = "contentores_ids_csv", length = 1000)
    private String contentoresIdsCsv;

    /** Selecao do formulario (contentores a certificar). */
    @Transient
    private List<Long> contentorIds = new ArrayList<>();

    /** Seleção do formulário (ids dos depósitos/lotes a certificar). */
    @Transient
    private List<Long> itemIds = new ArrayList<>();

    /** Id do item escolhido como amostra (do formulário). */
    @Transient
    private Long amostraId;

    @Column(length = 120)
    private String entidade;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dataPedido;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ResultadoCertificacao resultado = ResultadoCertificacao.PENDENTE;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dataResultado;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate validade;

    @Column(length = 60)
    private String numeroCertificado;

    /** Litros de vinho sujeitos a esta certificacao (pode preencher-se depois de fechada). */
    @Column(name = "litros_certificados", precision = 12, scale = 2)
    private java.math.BigDecimal litrosCertificados;

    public java.math.BigDecimal getLitrosCertificados() { return litrosCertificados; }
    public void setLitrosCertificados(java.math.BigDecimal litrosCertificados) { this.litrosCertificados = litrosCertificados; }

    /** Garrafas de 0,75 L inteiras que os litros certificados dao. */
    @Transient
    public Integer getGarrafasCertificadas() {
        return litrosCertificados == null ? null
                : litrosCertificados.divide(new java.math.BigDecimal("0.75"), 0, java.math.RoundingMode.FLOOR).intValue();
    }

    // ----- Engarrafado: de que contentor saem as garrafas para certificação -----

    /** Contentor de onde saem as garrafas para certificação (alvo ENGARRAFADO). */
    @Column(name = "contentor_id")
    private Long contentorId;

    /** Descrição legível do contentor (nome + local), para o resumo. */
    /** Lista dos contentores (podem ser varios) — por isso 2000 e nao 200. */
    @Column(length = 2000)
    private String contentorDescricao;

    /** Quantas garrafas foram tiradas para certificação. */
    @Column(nullable = false)
    private int garrafasCertificacao = 0;

    // ----- PDF do certificado (guardado na base de dados) -----

    @Lob
    @Column(name = "certificado_pdf", length = org.hibernate.Length.LONG32) // LONGBLOB no MySQL
    private byte[] certificadoPdf;

    @Column(length = 200)
    private String certificadoPdfNome;

    @Column(length = 100)
    private String certificadoPdfTipo;

    /** De que tipo e' o contentor de onde saem as amostras: garrafas ou bag-in-box. */
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_embalagem", nullable = false, length = 12)
    private pt.acv.adega.fichas.TipoEmbalagem tipoEmbalagem = pt.acv.adega.fichas.TipoEmbalagem.GARRAFA;

    public pt.acv.adega.fichas.TipoEmbalagem getTipoEmbalagem() { return tipoEmbalagem; }
    public void setTipoEmbalagem(pt.acv.adega.fichas.TipoEmbalagem tipoEmbalagem) { this.tipoEmbalagem = tipoEmbalagem; }

    public Long getContentorId() { return contentorId; }
    public void setContentorId(Long contentorId) { this.contentorId = contentorId; }

    public String getContentorDescricao() { return contentorDescricao; }
    public void setContentorDescricao(String contentorDescricao) { this.contentorDescricao = contentorDescricao; }

    public int getGarrafasCertificacao() { return garrafasCertificacao; }
    public void setGarrafasCertificacao(int garrafasCertificacao) { this.garrafasCertificacao = garrafasCertificacao; }

    public byte[] getCertificadoPdf() { return certificadoPdf; }
    public void setCertificadoPdf(byte[] certificadoPdf) { this.certificadoPdf = certificadoPdf; }

    public String getCertificadoPdfNome() { return certificadoPdfNome; }
    public void setCertificadoPdfNome(String certificadoPdfNome) { this.certificadoPdfNome = certificadoPdfNome; }

    public String getCertificadoPdfTipo() { return certificadoPdfTipo; }
    public void setCertificadoPdfTipo(String certificadoPdfTipo) { this.certificadoPdfTipo = certificadoPdfTipo; }

    @Transient
    public boolean isTemPdf() { return certificadoPdf != null && certificadoPdf.length > 0; }

    public AlvoCertificacao getAlvo() { return alvo; }
    public void setAlvo(AlvoCertificacao alvo) { this.alvo = alvo; }

    public Mosto getVinhoGranel() { return vinhoGranel; }
    public void setVinhoGranel(Mosto vinhoGranel) { this.vinhoGranel = vinhoGranel; }

    public VinhoEngarrafado getEngarrafado() { return engarrafado; }
    public void setEngarrafado(VinhoEngarrafado engarrafado) { this.engarrafado = engarrafado; }

    public String getItensIdsCsv() { return itensIdsCsv; }
    public void setItensIdsCsv(String itensIdsCsv) { this.itensIdsCsv = itensIdsCsv; }

    public String getItensDescricao() { return itensDescricao; }
    public void setItensDescricao(String itensDescricao) { this.itensDescricao = itensDescricao; }

    public String getContentoresIdsCsv() { return contentoresIdsCsv; }
    public void setContentoresIdsCsv(String contentoresIdsCsv) { this.contentoresIdsCsv = contentoresIdsCsv; }

    public List<Long> getContentorIds() { return contentorIds; }
    public void setContentorIds(List<Long> contentorIds) { this.contentorIds = contentorIds; }

    public List<Long> getItemIds() { return itemIds; }
    public void setItemIds(List<Long> itemIds) { this.itemIds = itemIds; }

    public Long getAmostraId() { return amostraId; }
    public void setAmostraId(Long amostraId) { this.amostraId = amostraId; }

    public String getEntidade() { return entidade; }
    public void setEntidade(String entidade) { this.entidade = entidade; }

    public LocalDate getDataPedido() { return dataPedido; }
    public void setDataPedido(LocalDate dataPedido) { this.dataPedido = dataPedido; }

    public ResultadoCertificacao getResultado() { return resultado; }
    public void setResultado(ResultadoCertificacao resultado) { this.resultado = resultado; }

    public LocalDate getDataResultado() { return dataResultado; }
    public void setDataResultado(LocalDate dataResultado) { this.dataResultado = dataResultado; }

    public LocalDate getValidade() { return validade; }
    public void setValidade(LocalDate validade) { this.validade = validade; }

    public String getNumeroCertificado() { return numeroCertificado; }
    public void setNumeroCertificado(String numeroCertificado) { this.numeroCertificado = numeroCertificado; }

    @Transient
    public String getAlvoDescricao() {
        if (alvo != null && alvo.isRecipiente()) return vinhoGranel != null ? vinhoGranel.getCodigo() : "—";
        return engarrafado != null ? (engarrafado.getCodigo() + " · " + engarrafado.getNome()) : "—";
    }
}
