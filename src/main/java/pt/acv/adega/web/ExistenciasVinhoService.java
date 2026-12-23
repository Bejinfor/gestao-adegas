package pt.acv.adega.web;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.acv.adega.fichas.*;
import pt.acv.adega.movimentos.MovimentoStock;
import pt.acv.adega.movimentos.MovimentoStockRepository;
import pt.acv.adega.movimentos.TipoAlvo;
import pt.acv.adega.processos.EstadoProcesso;
import pt.acv.adega.processos.certificacao.AlvoCertificacao;
import pt.acv.adega.processos.certificacao.ProcessoCertificacao;
import pt.acv.adega.processos.certificacao.ProcessoCertificacaoRepository;
import pt.acv.adega.processos.certificacao.ResultadoCertificacao;
import pt.acv.adega.processos.passagem.PassagemItem;
import pt.acv.adega.processos.passagem.ProcessoPassagemVinho;
import pt.acv.adega.processos.passagem.ProcessoPassagemVinhoRepository;
import pt.acv.adega.produtos.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Vinhos existentes (Listagens): o que ha de cada produto e em que recipiente,
 * hoje ou numa data anterior.
 *
 * <p>Hoje: le as fichas tal como estao. Numa data anterior: reconstroi cada
 * recipiente andando para tras a partir de hoje — quantidade na data = a de
 * hoje menos os movimentos feitos depois dela. (Andar para tras e' de
 * proposito: o stock inicial posto nas fichas nao tem movimento, mas conta.)
 * Mosto ou granel decide-se pela data em que o vinho passou a limpo; o
 * certificado, por haver certificacao aprovada fechada ate' a data e valida.
 */
@Service
public class ExistenciasVinhoService {

    public enum Produto {
        MOSTO("Mosto"), GRANEL("Vinho a granel"), ENGARRAFADO("Vinho engarrafado"), ROTULADO("Vinho rotulado");
        private final String descricao;
        Produto(String d) { this.descricao = d; }
        public String getDescricao() { return descricao; }
    }

    /** Uma linha da listagem: um recipiente com vinho. */
    public record Linha(Produto produto, String vinho, String recipiente, String local,
                        BigDecimal quantidade, String unidade, boolean certificado, LocalDate validade) {
        public Produto getProduto() { return produto; }
        public String getVinho() { return vinho; }
        public String getRecipiente() { return recipiente; }
        public String getLocal() { return local; }
        public BigDecimal getQuantidade() { return quantidade; }
        public String getUnidade() { return unidade; }
        public boolean isCertificado() { return certificado; }
        public LocalDate getValidade() { return validade; }
        public String getQuantidadeTexto() { return quantidade.stripTrailingZeros().toPlainString() + " " + unidade; }
    }

    private static final Set<String> ORIGENS_DE_MOSTO = Set.of("Moagem", "Entrada de mosto", "Atesto", "Remontagem");

    private final MostoRepository mostoRepo;
    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;
    private final ContentorGarrafasRepository garrafasRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final StockRotuladoRepository rotuladoRepo;
    private final VinhoEngarrafadoRepository engarrafadoRepo;
    private final MovimentoStockRepository movRepo;
    private final ProcessoPassagemVinhoRepository passagemRepo;
    private final ProcessoCertificacaoRepository certRepo;

    public ExistenciasVinhoService(MostoRepository mostoRepo, TalhaRepository talhaRepo, DepositoRepository depositoRepo,
                                   ContentorGarrafasRepository garrafasRepo, ContentorBagInBoxRepository bibRepo,
                                   StockRotuladoRepository rotuladoRepo, VinhoEngarrafadoRepository engarrafadoRepo,
                                   MovimentoStockRepository movRepo, ProcessoPassagemVinhoRepository passagemRepo,
                                   ProcessoCertificacaoRepository certRepo) {
        this.mostoRepo = mostoRepo;
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.garrafasRepo = garrafasRepo;
        this.bibRepo = bibRepo;
        this.rotuladoRepo = rotuladoRepo;
        this.engarrafadoRepo = engarrafadoRepo;
        this.movRepo = movRepo;
        this.passagemRepo = passagemRepo;
        this.certRepo = certRepo;
    }

    /** Linhas do produto, hoje (data null ou hoje) ou na data indicada. */
    @Transactional(readOnly = true)
    public List<Linha> listar(Produto produto, LocalDate data) {
        List<Linha> out = data == null || !data.isBefore(LocalDate.now()) ? hoje(produto) : naData(produto, data);
        out.sort(Comparator.comparing(Linha::vinho, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Linha::local, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Linha::recipiente, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    // ========================= hoje (fichas) =========================

    private List<Linha> hoje(Produto produto) {
        List<Linha> out = new ArrayList<>();
        switch (produto) {
            case MOSTO, GRANEL -> {
                for (Mosto m : mostoRepo.findAll()) {
                    if (m.getLitros() == null || m.getLitros().signum() <= 0) continue;
                    boolean granel = m.getEstado() == EstadoMosto.VINHO_GRANEL;
                    if (granel != (produto == Produto.GRANEL)) continue;
                    out.add(new Linha(produto, nome(m.getVinhoNome()), m.getLocalizacao(), m.getLocalNome(),
                            m.getLitros(), "L", m.isCertificado(), m.isCertificado() ? m.getValidadeCertificacao() : null));
                }
            }
            case ENGARRAFADO, ROTULADO -> {
                boolean rotulado = produto == Produto.ROTULADO;
                Map<Long, VinhoEngarrafado> veg = new HashMap<>();
                engarrafadoRepo.findAll().forEach(v -> veg.put(v.getId(), v));
                for (ContentorGarrafas c : garrafasRepo.findAll()) {
                    if (c.getGarrafasAtuais() <= 0 || c.isRotulado() != rotulado) continue;
                    VinhoEngarrafado v = c.getVinhoEngarrafadoId() != null ? veg.get(c.getVinhoEngarrafadoId()) : null;
                    boolean cert = c.isCertificado() || (v != null && v.isCertificado());
                    out.add(new Linha(produto, nome(c.getVinhoNome()), "Contentor " + c.getNome(), c.getLocalizacao(),
                            BigDecimal.valueOf(c.getGarrafasAtuais()), "garrafas", cert,
                            c.isCertificado() ? c.getValidadeCertificacao() : (v != null ? v.getValidadeCertificacao() : null)));
                }
                for (ContentorBagInBox c : bibRepo.findAll()) {
                    if (c.getUnidadesAtuais() <= 0 || c.isRotulado() != rotulado) continue;
                    VinhoEngarrafado v = c.getVinhoEmbaladoId() != null ? veg.get(c.getVinhoEmbaladoId()) : null;
                    boolean cert = c.isCertificado() || (v != null && v.isCertificado());
                    out.add(new Linha(produto, nome(c.getVinhoNome()), "Palete " + c.getNome(), c.getLocalizacao(),
                            BigDecimal.valueOf(c.getUnidadesAtuais()), "bag-in-box", cert,
                            c.isCertificado() ? c.getValidadeCertificacao() : (v != null ? v.getValidadeCertificacao() : null)));
                }
                if (rotulado) {
                    for (StockRotulado s : rotuladoRepo.findByGarrafasGreaterThanOrderByVinhoNomeAsc(0)) {
                        VinhoEngarrafado v = veg.get(s.getVinhoEngarrafadoId());
                        out.add(new Linha(produto, nome(s.getVinhoNome()), "Rotulado em caixas", s.getLocalNome(),
                                BigDecimal.valueOf(s.getGarrafas()), "garrafas", v != null && v.isCertificado(),
                                v != null ? v.getValidadeCertificacao() : null));
                    }
                }
            }
        }
        return out;
    }

    // ========================= numa data anterior =========================

    /** Estado de um recipiente para a reconstrucao. */
    private record Recipiente(TipoAlvo tipo, Long id, String nome, String local, BigDecimal saldoAtual,
                              String vinhoAtual, LocalDateTime criadoEm, boolean rotulado) { }

    private List<Linha> naData(Produto produto, LocalDate data) {
        LocalDateTime fimDoDia = data.atTime(LocalTime.MAX);
        List<TipoAlvo> tipos = switch (produto) {
            case MOSTO, GRANEL -> List.of(TipoAlvo.TALHA, TipoAlvo.DEPOSITO);
            case ENGARRAFADO -> List.of(TipoAlvo.CONTENTOR_GARRAFAS, TipoAlvo.PALETE_BIB);
            case ROTULADO -> List.of(TipoAlvo.CONTENTOR_GARRAFAS, TipoAlvo.PALETE_BIB, TipoAlvo.STOCK_ROTULADO);
        };
        Map<String, LocalDateTime> granelDesde = produto == Produto.MOSTO || produto == Produto.GRANEL ? granelDesde() : Map.of();
        List<ProcessoCertificacao> certificacoes = certificacoesAprovadas();

        List<Linha> out = new ArrayList<>();
        for (TipoAlvo tipo : tipos) {
            Map<Long, Recipiente> recipientes = recipientesAtuais(tipo);
            Map<Long, List<MovimentoStock>> movsPorRecipiente = new HashMap<>();
            for (MovimentoStock m : movRepo.findByTipoAlvoOrderByDataHoraDesc(tipo)) {
                movsPorRecipiente.computeIfAbsent(m.getAlvoId(), k -> new ArrayList<>()).add(m);
            }
            // Recipientes que ja nao existem mas tiveram movimentos (ex.: stock rotulado esgotado).
            for (Map.Entry<Long, List<MovimentoStock>> e : movsPorRecipiente.entrySet()) {
                if (recipientes.containsKey(e.getKey())) continue;
                MovimentoStock m0 = e.getValue().get(0);
                String nomeR = tipo == TipoAlvo.STOCK_ROTULADO ? "Rotulado em caixas" : m0.getAlvoNome();
                recipientes.put(e.getKey(), new Recipiente(tipo, e.getKey(), nomeR, m0.getLocal(),
                        BigDecimal.ZERO, null, null, tipo == TipoAlvo.STOCK_ROTULADO));
            }

            for (Recipiente r : recipientes.values()) {
                List<MovimentoStock> movs = movsPorRecipiente.getOrDefault(r.id(), List.of());  // mais recentes primeiro
                BigDecimal depois = BigDecimal.ZERO;
                MovimentoStock ultimoAteData = null;
                MovimentoStock primeiroDepois = null;
                for (MovimentoStock m : movs) {
                    if (m.getDataHora() != null && m.getDataHora().isAfter(fimDoDia)) {
                        depois = depois.add(m.getQuantidade() != null ? m.getQuantidade() : BigDecimal.ZERO);
                        primeiroDepois = m;
                    } else if (ultimoAteData == null) {
                        ultimoAteData = m;
                    }
                }
                // Recipiente criado depois da data e sem nada registado antes: ainda nao existia.
                if (ultimoAteData == null && r.criadoEm() != null && r.criadoEm().isAfter(fimDoDia)) continue;
                BigDecimal saldo = r.saldoAtual().subtract(depois);
                if (saldo.signum() <= 0) continue;

                String vinho = vinhoNaData(movs, fimDoDia, r.vinhoAtual(), primeiroDepois);
                Produto naquelaData = switch (tipo) {
                    case TALHA, DEPOSITO -> eraGranel(vinho, ultimoAteData, granelDesde, fimDoDia) ? Produto.GRANEL : Produto.MOSTO;
                    case STOCK_ROTULADO -> Produto.ROTULADO;
                    default -> r.rotulado() ? Produto.ROTULADO : Produto.ENGARRAFADO;
                };
                if (naquelaData != produto) continue;

                ProcessoCertificacao cert = certificacaoValida(certificacoes, vinho, fasesQueContam(produto), data);
                String unidade = switch (tipo) { case TALHA, DEPOSITO -> "L"; case PALETE_BIB -> "bag-in-box"; default -> "garrafas"; };
                out.add(new Linha(produto, nome(vinho), r.nome(), r.local(), saldo, unidade,
                        cert != null, cert != null ? cert.getValidade() : null));
            }
        }
        return out;
    }

    private Map<Long, Recipiente> recipientesAtuais(TipoAlvo tipo) {
        Map<Long, Recipiente> out = new LinkedHashMap<>();
        switch (tipo) {
            case TALHA -> {
                Map<Long, String> vinhoPorTalha = new HashMap<>();
                for (Mosto m : mostoRepo.findAll()) {
                    if (m.getTalha() != null && m.getLitros() != null && m.getLitros().signum() > 0 && m.getVinhoNome() != null) {
                        vinhoPorTalha.putIfAbsent(m.getTalha().getId(), m.getVinhoNome());
                    }
                }
                for (Talha t : talhaRepo.findAll()) {
                    out.put(t.getId(), new Recipiente(tipo, t.getId(), "Talha " + t.getIdentificacao(),
                            t.getAdega() != null ? "Adega " + t.getAdega().getNome() : "—", zero(t.getVolumeAtualLitros()),
                            vinhoPorTalha.get(t.getId()), t.getDataCriacao(), false));
                }
            }
            case DEPOSITO -> {
                Map<Long, String> vinhoPorDeposito = new HashMap<>();
                for (Mosto m : mostoRepo.findAll()) {
                    if (m.getDeposito() != null && m.getLitros() != null && m.getLitros().signum() > 0 && m.getVinhoNome() != null) {
                        vinhoPorDeposito.putIfAbsent(m.getDeposito().getId(), m.getVinhoNome());
                    }
                }
                for (Deposito d : depositoRepo.findAll()) {
                    out.put(d.getId(), new Recipiente(tipo, d.getId(), "Depósito " + d.getIdentificacao(), d.getLocalizacao(),
                            zero(d.getVolumeAtualLitros()), vinhoPorDeposito.get(d.getId()), d.getDataCriacao(), false));
                }
            }
            case CONTENTOR_GARRAFAS -> {
                for (ContentorGarrafas c : garrafasRepo.findAll()) {
                    out.put(c.getId(), new Recipiente(tipo, c.getId(), "Contentor " + c.getNome(), c.getLocalizacao(),
                            BigDecimal.valueOf(c.getGarrafasAtuais()), c.getVinhoNome(), c.getDataCriacao(), c.isRotulado()));
                }
            }
            case PALETE_BIB -> {
                for (ContentorBagInBox c : bibRepo.findAll()) {
                    out.put(c.getId(), new Recipiente(tipo, c.getId(), "Palete " + c.getNome(), c.getLocalizacao(),
                            BigDecimal.valueOf(c.getUnidadesAtuais()), c.getVinhoNome(), c.getDataCriacao(), c.isRotulado()));
                }
            }
            case STOCK_ROTULADO -> {
                for (StockRotulado s : rotuladoRepo.findAll()) {
                    out.put(s.getId(), new Recipiente(tipo, s.getId(), "Rotulado em caixas", s.getLocalNome(),
                            BigDecimal.valueOf(s.getGarrafas()), s.getVinhoNome(), null, true));
                }
            }
            default -> { }
        }
        return out;
    }

    /** O vinho que estava la: o do ultimo movimento ate' a data; senao o de hoje; senao o do primeiro movimento depois. */
    private String vinhoNaData(List<MovimentoStock> movs, LocalDateTime fimDoDia, String atual, MovimentoStock primeiroDepois) {
        for (MovimentoStock m : movs) {
            if (m.getDataHora() != null && !m.getDataHora().isAfter(fimDoDia) && m.getVinhoNome() != null) return m.getVinhoNome();
        }
        if (atual != null) return atual;
        for (int i = movs.size() - 1; i >= 0; i--) {  // do mais antigo para o mais recente
            MovimentoStock m = movs.get(i);
            if (m.getDataHora() != null && m.getDataHora().isAfter(fimDoDia) && m.getVinhoNome() != null) return m.getVinhoNome();
        }
        return primeiroDepois != null ? primeiroDepois.getVinhoNome() : null;
    }

    /**
     * Desde quando cada vinho e' vinho a granel: a data em que passou a limpo
     * (fecho da passagem) ou, se entrou ja' como granel (stock inicial,
     * entrada, lote), a data da ficha.
     */
    private Map<String, LocalDateTime> granelDesde() {
        Map<Long, LocalDateTime> passagemDoMosto = new HashMap<>();
        for (ProcessoPassagemVinho p : passagemRepo.findAll()) {
            if (p.getEstado() != EstadoProcesso.FECHADO || p.getDataFecho() == null) continue;
            for (PassagemItem it : p.getItens()) passagemDoMosto.merge(it.getMostoId(), p.getDataFecho(), (a, b) -> a.isBefore(b) ? a : b);
        }
        Map<String, LocalDateTime> out = new HashMap<>();
        for (Mosto m : mostoRepo.findAll()) {
            if (m.getEstado() != EstadoMosto.VINHO_GRANEL || m.getVinhoNome() == null) continue;
            LocalDateTime desde = passagemDoMosto.getOrDefault(m.getId(),
                    m.getDataProducao() != null ? m.getDataProducao() : m.getDataCriacao());
            if (desde != null) out.merge(m.getVinhoNome(), desde, (a, b) -> a.isBefore(b) ? a : b);
        }
        return out;
    }

    private boolean eraGranel(String vinho, MovimentoStock ultimoAteData, Map<String, LocalDateTime> granelDesde,
                              LocalDateTime fimDoDia) {
        LocalDateTime desde = vinho != null ? granelDesde.get(vinho) : null;
        if (desde != null) return !desde.isAfter(fimDoDia);
        // Sem ficha que o diga: pelo tipo do ultimo movimento ate' a data.
        if (ultimoAteData != null && ultimoAteData.getOrigem() != null) {
            for (String o : ORIGENS_DE_MOSTO) if (ultimoAteData.getOrigem().startsWith(o)) return false;
            return true;
        }
        return false;
    }

    private List<ProcessoCertificacao> certificacoesAprovadas() {
        List<ProcessoCertificacao> out = new ArrayList<>();
        for (ProcessoCertificacao p : certRepo.findAll()) {
            if (p.getEstado() == EstadoProcesso.FECHADO && p.getResultado() == ResultadoCertificacao.APROVADO
                    && p.getDataFecho() != null) out.add(p);
        }
        return out;
    }

    /**
     * Que certificacoes contam para cada produto. O mosto certificado continua
     * certificado depois de passar a granel (e' a mesma ficha).
     */
    private static Set<AlvoCertificacao> fasesQueContam(Produto produto) {
        return switch (produto) {
            case MOSTO -> Set.of(AlvoCertificacao.MOSTO);
            case GRANEL -> Set.of(AlvoCertificacao.MOSTO, AlvoCertificacao.GRANEL);
            default -> Set.of(AlvoCertificacao.ENGARRAFADO);
        };
    }

    /** Certificacao aprovada, fechada ate' a data e valida nessa data, para o vinho e a fase. */
    private ProcessoCertificacao certificacaoValida(List<ProcessoCertificacao> lista, String vinho,
                                                    Set<AlvoCertificacao> fases, LocalDate data) {
        if (vinho == null) return null;
        for (ProcessoCertificacao p : lista) {
            if (!fases.contains(p.getAlvo())) continue;
            if (p.getDataFecho().toLocalDate().isAfter(data)) continue;
            if (p.getValidade() != null && p.getValidade().isBefore(data)) continue;
            if (vinhosDa(p).contains(vinho)) return p;
        }
        return null;
    }

    /** Nomes dos vinhos certificados num processo. */
    private Set<String> vinhosDa(ProcessoCertificacao p) {
        Set<String> out = new HashSet<>();
        if (p.getAlvo().isRecipiente()) {
            if (p.getVinhoGranel() != null && p.getVinhoGranel().getVinhoNome() != null) out.add(p.getVinhoGranel().getVinhoNome());
            for (Long id : ids(p.getItensIdsCsv())) mostoRepo.findById(id).map(Mosto::getVinhoNome).ifPresent(out::add);
        } else {
            if (p.getEngarrafado() != null && p.getEngarrafado().getNome() != null) out.add(p.getEngarrafado().getNome());
            boolean bib = p.getTipoEmbalagem() == TipoEmbalagem.BAG_IN_BOX;
            List<Long> conts = ids(p.getContentoresIdsCsv());
            if (p.getContentorId() != null) conts.add(p.getContentorId());
            for (Long id : conts) {
                (bib ? bibRepo.findById(id).map(ContentorBagInBox::getVinhoNome)
                        : garrafasRepo.findById(id).map(ContentorGarrafas::getVinhoNome)).ifPresent(out::add);
            }
        }
        out.remove(null);
        return out;
    }

    private static List<Long> ids(String csv) {
        List<Long> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) return out;
        for (String s : csv.split(",")) {
            try { out.add(Long.valueOf(s.trim())); } catch (Exception ignored) { }
        }
        return out;
    }

    private static String nome(String v) { return v != null && !v.isBlank() ? v : "Vinho sem nome"; }
    private static BigDecimal zero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
