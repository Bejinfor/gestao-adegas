package pt.acv.adega.movimentos;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.DepositoRepository;
import pt.acv.adega.fichas.Talha;
import pt.acv.adega.fichas.TalhaRepository;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Correcao manual do volume de uma talha ou deposito, ou das garrafas de um
 * contentor / unidades de uma palete bag-in-box. Os movimentos podem deixar a
 * quantidade errada (ate acima da capacidade); aqui acerta-se para o que la
 * esta de facto e fica uma linha no livro de movimentos com o antes, o depois
 * e o motivo. Nas talhas/depositos as fichas de mosto/vinho acompanham.
 */
@Service
public class CorrecaoVolumeService {

    /** Origem das linhas no livro de movimentos — tambem usada para as encontrar. */
    public static final String ORIGEM = "Correção de volume";

    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;
    private final MostoRepository mostoRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final MovimentoStockService movimentos;
    private final pt.acv.adega.fichas.ConsumivelRepository consumivelRepo;
    private final pt.acv.adega.fichas.CertificacaoContentorService certContentor;

    public CorrecaoVolumeService(TalhaRepository talhaRepo, DepositoRepository depositoRepo,
                                 MostoRepository mostoRepo, ContentorGarrafasRepository contentorRepo,
                                 ContentorBagInBoxRepository bibRepo, MovimentoStockService movimentos,
            pt.acv.adega.fichas.CertificacaoContentorService certContentor,
            pt.acv.adega.fichas.ConsumivelRepository consumivelRepo) {
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.mostoRepo = mostoRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
        this.movimentos = movimentos;
        this.certContentor = certContentor;
        this.consumivelRepo = consumivelRepo;
    }

    /** Devolve o texto do que foi feito, para a mensagem de sucesso. */
    @Transactional
    public String corrigirTalha(Long id, BigDecimal novo, String motivo) {
        Talha t = talhaRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Talha não encontrada."));
        BigDecimal anterior = zero(t.getVolumeAtualLitros());
        validar(anterior, novo, motivo);
        List<Mosto> fichas = mostoRepo.findByTalhaId(id);
        String fichasTxt = ajustarFichas(fichas, novo);
        t.setVolumeAtualLitros(novo);
        talhaRepo.save(t);
        String descricao = descricao(anterior, novo, t.getCapacidadeLitros(), "L", motivo, fichasTxt);
        movimentos.talha(t, novo.subtract(anterior), ORIGEM, descricao, vinho(fichas));
        return "Talha " + t.getIdentificacao() + ": " + anterior.toPlainString() + " L → " + novo.toPlainString() + " L";
    }

    @Transactional
    public String corrigirDeposito(Long id, BigDecimal novo, String motivo) {
        Deposito d = depositoRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Depósito não encontrado."));
        BigDecimal anterior = zero(d.getVolumeAtualLitros());
        validar(anterior, novo, motivo);
        List<Mosto> fichas = mostoRepo.findByDepositoId(id);
        String fichasTxt = ajustarFichas(fichas, novo);
        d.setVolumeAtualLitros(novo);
        depositoRepo.save(d);
        String descricao = descricao(anterior, novo, d.getCapacidadeLitros(), "L", motivo, fichasTxt);
        movimentos.deposito(d, novo.subtract(anterior), ORIGEM, descricao, vinho(fichas));
        return "Depósito " + d.getIdentificacao() + ": " + anterior.toPlainString() + " L → " + novo.toPlainString() + " L";
    }

    @Transactional
    public String corrigirContentor(Long id, BigDecimal novo, String motivo) {
        ContentorGarrafas c = contentorRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Contentor não encontrado."));
        int anterior = c.getGarrafasAtuais();
        int n = inteiro(novo, "garrafas");
        validar(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n), motivo);
        c.setGarrafasAtuais(n);
        contentorRepo.save(c);
        certContentor.retirarSeVazio(c, ORIGEM);
        String descricao = descricao(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n),
                c.getCapacidadeGarrafas() > 0 ? BigDecimal.valueOf(c.getCapacidadeGarrafas()) : null,
                "garrafas", motivo, "");
        movimentos.contentor(c, n - anterior, ORIGEM, descricao, null);
        return "Contentor " + c.getNome() + ": " + anterior + " → " + n + " garrafas";
    }

    @Transactional
    public String corrigirPalete(Long id, BigDecimal novo, String motivo) {
        ContentorBagInBox c = bibRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Palete não encontrada."));
        int anterior = c.getUnidadesAtuais();
        int n = inteiro(novo, "unidades");
        validar(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n), motivo);
        c.setUnidadesAtuais(n);
        bibRepo.save(c);
        certContentor.retirarSeVazio(c, ORIGEM);
        String descricao = descricao(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n),
                c.getCapacidadeUnidades() > 0 ? BigDecimal.valueOf(c.getCapacidadeUnidades()) : null,
                "unidades", motivo, "");
        movimentos.palete(c, n - anterior, ORIGEM, descricao, null);
        return "Palete " + c.getNome() + ": " + anterior + " → " + n + " unidades";
    }

    /** Acerto do stock de um consumivel (so' o administrador — ver SecurityConfig). */
    @Transactional
    public String corrigirConsumivel(Long id, BigDecimal novo, String motivo) {
        pt.acv.adega.fichas.Consumivel c = consumivelRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Consumível não encontrado."));
        String unidade = c.getUnidade() != null && !c.getUnidade().isBlank() ? c.getUnidade() : "un";
        int anterior = c.getStock();
        int n = inteiro(novo, unidade);
        validar(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n), motivo);
        c.setStock(n);
        consumivelRepo.save(c);
        String descricao = descricao(BigDecimal.valueOf(anterior), BigDecimal.valueOf(n), null, unidade, motivo, "");
        movimentos.consumivel(c, n - anterior, ORIGEM, descricao);
        return c.getDescricao() + ": " + anterior + " → " + n + " " + unidade;
    }

    /** Garrafas e unidades contam-se por inteiro. */
    private int inteiro(BigDecimal v, String unidade) {
        if (v == null || v.signum() < 0) throw new IllegalArgumentException("Indique o número correto de " + unidade + " (0 ou mais).");
        try {
            return v.stripTrailingZeros().intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("O número de " + unidade + " tem de ser inteiro.");
        }
    }

    private void validar(BigDecimal anterior, BigDecimal novo, String motivo) {
        if (novo == null || novo.signum() < 0) throw new IllegalArgumentException("Indique o volume correto (0 ou mais litros).");
        if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException("Indique o motivo da correção.");
        if (novo.compareTo(anterior) == 0) throw new IllegalArgumentException("O valor indicado é igual ao atual — nada a corrigir.");
    }

    /**
     * As fichas com litros acompanham o volume: se ha uma so', fica com o
     * volume novo; se ha varias, cada uma e' ajustada na mesma proporcao (a
     * ultima apanha o arredondamento, para a soma bater certo).
     */
    private String ajustarFichas(List<Mosto> todas, BigDecimal novo) {
        List<Mosto> fichas = new ArrayList<>();
        BigDecimal soma = BigDecimal.ZERO;
        for (Mosto m : todas) {
            if (m.getLitros() != null && m.getLitros().signum() > 0) {
                fichas.add(m);
                soma = soma.add(m.getLitros());
            }
        }
        if (fichas.isEmpty()) return "";
        List<String> partes = new ArrayList<>();
        BigDecimal resto = novo;
        for (int i = 0; i < fichas.size(); i++) {
            Mosto m = fichas.get(i);
            BigDecimal antes = m.getLitros();
            BigDecimal depois = (i == fichas.size() - 1)
                    ? resto
                    : novo.multiply(antes).divide(soma, 2, RoundingMode.HALF_UP);
            resto = resto.subtract(depois);
            m.setLitros(depois);
            mostoRepo.save(m);
            partes.add(m.getCodigo() + " " + antes.toPlainString() + "→" + depois.toPlainString() + " L");
        }
        return String.join(", ", partes);
    }

    private String descricao(BigDecimal anterior, BigDecimal novo, BigDecimal capacidade, String unidade,
                             String motivo, String fichas) {
        StringBuilder s = new StringBuilder("De ").append(anterior.toPlainString()).append(' ').append(unidade)
                .append(" para ").append(novo.toPlainString()).append(' ').append(unidade);
        if (capacidade != null) s.append(" (capacidade ").append(capacidade.toPlainString()).append(' ').append(unidade).append(')');
        s.append(". Motivo: ").append(motivo.trim());
        if (!fichas.isEmpty()) s.append(". Fichas: ").append(fichas);
        return s.length() > 300 ? s.substring(0, 299) + "…" : s.toString();
    }

    private String vinho(List<Mosto> fichas) {
        for (Mosto m : fichas) {
            if (m.getVinhoNome() != null && !m.getVinhoNome().isBlank()) return m.getVinhoNome();
        }
        return null;
    }

    private BigDecimal zero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
