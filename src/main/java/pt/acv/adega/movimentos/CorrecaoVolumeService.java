package pt.acv.adega.movimentos;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
 * Correcao manual do volume de uma talha ou deposito. Os movimentos podem
 * deixar o volume errado (ate acima da capacidade); aqui acerta-se o volume
 * para o que la esta de facto, as fichas de mosto/vinho acompanham, e fica
 * uma linha no livro de movimentos com o antes, o depois e o motivo.
 */
@Service
public class CorrecaoVolumeService {

    /** Origem das linhas no livro de movimentos — tambem usada para as encontrar. */
    public static final String ORIGEM = "Correção de volume";

    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;
    private final MostoRepository mostoRepo;
    private final MovimentoStockService movimentos;

    public CorrecaoVolumeService(TalhaRepository talhaRepo, DepositoRepository depositoRepo,
                                 MostoRepository mostoRepo, MovimentoStockService movimentos) {
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.mostoRepo = mostoRepo;
        this.movimentos = movimentos;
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
        String descricao = descricao(anterior, novo, t.getCapacidadeLitros(), motivo, fichasTxt);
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
        String descricao = descricao(anterior, novo, d.getCapacidadeLitros(), motivo, fichasTxt);
        movimentos.deposito(d, novo.subtract(anterior), ORIGEM, descricao, vinho(fichas));
        return "Depósito " + d.getIdentificacao() + ": " + anterior.toPlainString() + " L → " + novo.toPlainString() + " L";
    }

    private void validar(BigDecimal anterior, BigDecimal novo, String motivo) {
        if (novo == null || novo.signum() < 0) throw new IllegalArgumentException("Indique o volume correto (0 ou mais litros).");
        if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException("Indique o motivo da correção.");
        if (novo.compareTo(anterior) == 0) throw new IllegalArgumentException("O volume indicado é igual ao atual — nada a corrigir.");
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

    private String descricao(BigDecimal anterior, BigDecimal novo, BigDecimal capacidade, String motivo, String fichas) {
        StringBuilder s = new StringBuilder("De ").append(anterior.toPlainString())
                .append(" L para ").append(novo.toPlainString()).append(" L");
        if (capacidade != null) s.append(" (capacidade ").append(capacidade.toPlainString()).append(" L)");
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
