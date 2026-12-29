package pt.acv.adega.processos.atesto;

import jakarta.persistence.*;
import pt.acv.adega.fichas.Adega;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.Talha;
import pt.acv.adega.processos.Fase;
import pt.acv.adega.processos.Processo;

import java.math.BigDecimal;

/**
 * Processo de Atesto (Fase 4, ponto 4.2). Transfere mosto de um recipiente
 * (origem) para outro (destino). Ao fechar, aplica o controlo de capacidade
 * nos dois lados: o destino nao pode passar a sua capacidade e a origem nao
 * pode ficar a dar mais do que tem.
 */
@Entity
@Table(name = "processo_atesto")
public class ProcessoAtesto extends Processo {

    public static final String PREFIXO = "ATE";
    public static final Fase FASE = Fase.FASE_4;

    /** Adega do recipiente atestado (destino); ajuda a filtrar os recipientes. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "adega_id")
    private Adega adega;

    // --- Origem (de onde sai o mosto) ---
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "talha_origem_id")
    private Talha talhaOrigem;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "deposito_origem_id")
    private Deposito depositoOrigem;

    // --- Destino (recipiente atestado) ---
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "talha_destino_id")
    private Talha talhaDestino;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "deposito_destino_id")
    private Deposito depositoDestino;

    @Column(precision = 12, scale = 2)
    private BigDecimal litros;

    /**
     * Vinho atestado, vindo do planeamento da moagem. Fica gravado para o
     * atesto se poder reabrir no sitio certo e para aparecer na ficha/recibo -
     * sem isto o vinho perdia-se assim que o processo era guardado.
     */
    @Column(name = "vinho_id")
    private Long vinhoId;

    @Column(name = "vinho_nome", length = 160)
    private String vinhoNome;

    /** Vinho com que fica o que entrou no destino (o que la' estava; ou o da origem, se estava vazio). */
    @Column(name = "vinho_destino_nome", length = 160)
    private String vinhoDestinoNome;

    public String getVinhoDestinoNome() { return vinhoDestinoNome; }
    public void setVinhoDestinoNome(String vinhoDestinoNome) { this.vinhoDestinoNome = vinhoDestinoNome; }

    /**
     * Que fichas de mosto foram mexidas ao fechar, para o reabrir saber
     * desfazer: de onde saiu o vinho, para onde foi, e se essa do destino foi
     * criada por este atesto.
     */
    /**
     * Litros que saíram mesmo da origem. Pode ser menos do que os litros do
     * atesto, quando se tirou mais do que o recipiente tinha (fica a zero).
     * E' o que o reabrir tem de devolver - senao a origem ficava com litros a
     * mais do que os que tinha antes.
     */
    @Column(name = "litros_da_origem", precision = 12, scale = 2)
    private BigDecimal litrosDaOrigem;

    @Column(name = "mosto_origem_id")
    private Long mostoOrigemId;

    @Column(name = "mosto_destino_id")
    private Long mostoDestinoId;

    @Column(nullable = false)
    private boolean destinoCriado = false;

    /** Referencias vindas do formulario ("TALHA:id"/"DEPOSITO:id"). Nao persistem. */
    @Transient
    private String origemRef;
    @Transient
    private String destinoRef;

    public Adega getAdega() { return adega; }
    public void setAdega(Adega adega) { this.adega = adega; }

    public Talha getTalhaOrigem() { return talhaOrigem; }
    public void setTalhaOrigem(Talha talhaOrigem) { this.talhaOrigem = talhaOrigem; }

    public Deposito getDepositoOrigem() { return depositoOrigem; }
    public void setDepositoOrigem(Deposito depositoOrigem) { this.depositoOrigem = depositoOrigem; }

    public Talha getTalhaDestino() { return talhaDestino; }
    public void setTalhaDestino(Talha talhaDestino) { this.talhaDestino = talhaDestino; }

    public Deposito getDepositoDestino() { return depositoDestino; }
    public void setDepositoDestino(Deposito depositoDestino) { this.depositoDestino = depositoDestino; }

    public BigDecimal getLitros() { return litros; }
    public void setLitros(BigDecimal litros) { this.litros = litros; }

    public String getOrigemRef() {
        if (origemRef != null) return origemRef;
        if (talhaOrigem != null) return "TALHA:" + talhaOrigem.getId();
        if (depositoOrigem != null) return "DEPOSITO:" + depositoOrigem.getId();
        return "";
    }
    public void setOrigemRef(String origemRef) { this.origemRef = origemRef; }

    public String getDestinoRef() {
        if (destinoRef != null) return destinoRef;
        if (talhaDestino != null) return "TALHA:" + talhaDestino.getId();
        if (depositoDestino != null) return "DEPOSITO:" + depositoDestino.getId();
        return "";
    }
    public void setDestinoRef(String destinoRef) { this.destinoRef = destinoRef; }

    @Transient
    public String getOrigemDescricao() {
        if (talhaOrigem != null) return "Talha " + talhaOrigem.getIdentificacao();
        if (depositoOrigem != null) return "Depósito " + depositoOrigem.getIdentificacao();
        return "—";
    }

    @Transient
    public String getDestinoDescricao() {
        if (talhaDestino != null) return "Talha " + talhaDestino.getIdentificacao();
        if (depositoDestino != null) return "Depósito " + depositoDestino.getIdentificacao();
        return "—";
    }

    public BigDecimal getLitrosDaOrigem() { return litrosDaOrigem; }
    public void setLitrosDaOrigem(BigDecimal litrosDaOrigem) { this.litrosDaOrigem = litrosDaOrigem; }

    public Long getMostoOrigemId() { return mostoOrigemId; }
    public void setMostoOrigemId(Long mostoOrigemId) { this.mostoOrigemId = mostoOrigemId; }

    public Long getMostoDestinoId() { return mostoDestinoId; }
    public void setMostoDestinoId(Long mostoDestinoId) { this.mostoDestinoId = mostoDestinoId; }

    public boolean isDestinoCriado() { return destinoCriado; }
    public void setDestinoCriado(boolean destinoCriado) { this.destinoCriado = destinoCriado; }

    public Long getVinhoId() { return vinhoId; }
    public void setVinhoId(Long vinhoId) { this.vinhoId = vinhoId; }

    public String getVinhoNome() { return vinhoNome; }
    public void setVinhoNome(String vinhoNome) { this.vinhoNome = vinhoNome; }
}
