package pt.acv.adega.tratamentos;

import org.springframework.stereotype.Service;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.DepositoRepository;
import pt.acv.adega.fichas.Talha;
import pt.acv.adega.fichas.TalhaRepository;
import pt.acv.adega.planeamento.PlaneamentoVinho;
import pt.acv.adega.processos.moagem.ProcessoMoagem;
import pt.acv.adega.processos.moagem.ProcessoMoagemRepository;
import pt.acv.adega.produtos.EstadoMosto;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;

import java.math.BigDecimal;
import java.util.*;

/**
 * Dados de seleção partilhados pelos tratamentos enológicos e pelas análises:
 * dada uma categoria (mosto ou vinho a granel), devolve as adegas, os vinhos de
 * cada adega e os recipientes (talhas/depósitos) onde cada vinho está, com as
 * quantidades. Serve para o formulário: escolher adega → vinho → ver onde está.
 */
@Service
public class LocalizacaoVinhoService {

    private final MostoRepository mostoRepo;
    private final ProcessoMoagemRepository moagemRepo;
    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;

    /** Nome usado quando o recipiente tem vinho mas não há ficha (ou a ficha não tem nome). */
    static final String SEM_FICHA = "Sem ficha de vinho";
    static final String SEM_NOME = "Vinho sem nome";
    private static final String SEM_LOCAL_REF = "SEM_LOCAL";

    public LocalizacaoVinhoService(MostoRepository mostoRepo, ProcessoMoagemRepository moagemRepo,
                                   TalhaRepository talhaRepo, DepositoRepository depositoRepo) {
        this.mostoRepo = mostoRepo;
        this.moagemRepo = moagemRepo;
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
    }

    /**
     * Estrutura por categoria: MOSTO (fermentação/atesto) e GRANEL. Os
     * recipientes com litros mas sem ficha de vinho entram também, para se
     * poderem analisar: talhas na fase de mosto, depósitos na fase a granel.
     */
    public Map<String, Object> dadosPorCategoria() {
        Set<String> comFicha = new HashSet<>();
        for (Mosto m : mostoRepo.findAll()) {
            if (m.getLitros() == null || m.getLitros().signum() <= 0) continue;
            if (m.getTalha() != null) comFicha.add("T" + m.getTalha().getId());
            if (m.getDeposito() != null) comFicha.add("D" + m.getDeposito().getId());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(CategoriaVinho.MOSTO.name(), dados(List.of(EstadoMosto.EM_FERMENTACAO, EstadoMosto.ATESTADO), comFicha, true));
        out.put(CategoriaVinho.GRANEL.name(), dados(List.of(EstadoMosto.VINHO_GRANEL), comFicha, false));
        return out;
    }

    /** Para um conjunto de estados, agrega adegas, vinhos por adega e recipientes por (adega|vinho). */
    private Map<String, Object> dados(List<EstadoMosto> estados, Set<String> comFicha, boolean talhasSemFicha) {
        Map<Long, PlaneamentoVinho> plano = new HashMap<>();
        for (ProcessoMoagem mo : moagemRepo.findAll()) {
            if (mo.getPlano() != null) plano.put(mo.getId(), mo.getPlano());
        }

        // Chave do local: "ADEGA:id" ou "ARMAZEM:id" — os depositos podem
        // estar num armazem, e nesse caso tem de aparecer na mesma.
        Map<String, String> adegaNomes = new LinkedHashMap<>();
        Map<String, LinkedHashSet<String>> vinhosTmp = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> recipientes = new LinkedHashMap<>();

        for (EstadoMosto est : estados) {
            for (Mosto m : mostoRepo.findByEstadoOrderByDataProducaoDesc(est)) {
                if (!temLitros(m.getLitros())) continue; // recipiente já vazio
                String localRef;
                String local;
                if (m.getTalha() != null) {
                    localRef = talhaLocalRef(m.getTalha());
                    local = "Talha " + m.getTalha().getIdentificacao();
                    adegaNomes.putIfAbsent(localRef, talhaLocalNome(m.getTalha()));
                } else if (m.getDeposito() != null) {
                    localRef = depositoLocalRef(m.getDeposito());
                    local = "Depósito " + m.getDeposito().getIdentificacao();
                    adegaNomes.putIfAbsent(localRef, depositoLocalNome(m.getDeposito()));
                } else {
                    continue;
                }
                String nome = nomeVinho(m, plano);
                if (nome == null || nome.isBlank()) nome = SEM_NOME;
                adicionar(vinhosTmp, recipientes, localRef, nome, local, m.getCodigo(), m.getLitros());
            }
        }

        // Recipientes com vinho registado só no volume (sem ficha de mosto/vinho).
        if (talhasSemFicha) {
            for (Talha t : talhaRepo.findAll()) {
                if (!temLitros(t.getVolumeAtualLitros()) || comFicha.contains("T" + t.getId())) continue;
                String localRef = talhaLocalRef(t);
                adegaNomes.putIfAbsent(localRef, talhaLocalNome(t));
                adicionar(vinhosTmp, recipientes, localRef, SEM_FICHA, "Talha " + t.getIdentificacao(),
                        t.getCodigo(), t.getVolumeAtualLitros());
            }
        } else {
            for (Deposito d : depositoRepo.findAll()) {
                if (!temLitros(d.getVolumeAtualLitros()) || comFicha.contains("D" + d.getId())) continue;
                String localRef = depositoLocalRef(d);
                adegaNomes.putIfAbsent(localRef, depositoLocalNome(d));
                adicionar(vinhosTmp, recipientes, localRef, SEM_FICHA, "Depósito " + d.getIdentificacao(),
                        d.getCodigo(), d.getVolumeAtualLitros());
            }
        }

        List<Map<String, Object>> adegas = new ArrayList<>();
        adegaNomes.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.nullsLast(String::compareToIgnoreCase)))
                .forEach(e -> {
                    Map<String, Object> a = new LinkedHashMap<>();
                    a.put("id", e.getKey());
                    a.put("nome", e.getValue());
                    adegas.add(a);
                });
        Map<String, List<String>> vinhosPorAdega = new LinkedHashMap<>();
        for (Map.Entry<String, LinkedHashSet<String>> e : vinhosTmp.entrySet()) {
            vinhosPorAdega.put(e.getKey(), new ArrayList<>(e.getValue()));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("adegas", adegas);
        out.put("vinhosPorAdega", vinhosPorAdega);
        out.put("recipientes", recipientes);
        return out;
    }

    private static void adicionar(Map<String, LinkedHashSet<String>> vinhosTmp,
                                  Map<String, List<Map<String, Object>>> recipientes,
                                  String localRef, String nome, String local, String codigo, BigDecimal litros) {
        vinhosTmp.computeIfAbsent(localRef, k -> new LinkedHashSet<>()).add(nome);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("local", local);
        r.put("codigo", codigo);
        r.put("litros", litros == null ? "0" : litros.toPlainString());
        r.put("vinho", nome);
        recipientes.computeIfAbsent(localRef + "|" + nome, k -> new ArrayList<>()).add(r);
    }

    private static boolean temLitros(BigDecimal l) { return l != null && l.signum() > 0; }

    private static String talhaLocalRef(Talha t) {
        return t.getAdega() != null ? "ADEGA:" + t.getAdega().getId() : SEM_LOCAL_REF;
    }
    private static String talhaLocalNome(Talha t) {
        return t.getAdega() != null ? "Adega " + t.getAdega().getNome() : "Sem adega/armazém";
    }
    private static String depositoLocalRef(Deposito d) {
        return d.getLocalRef().isEmpty() ? SEM_LOCAL_REF : d.getLocalRef();
    }
    private static String depositoLocalNome(Deposito d) {
        return d.getLocalRef().isEmpty() ? "Sem adega/armazém" : d.getLocalizacao();
    }

    private String nomeVinho(Mosto m, Map<Long, PlaneamentoVinho> plano) {
        if (m.getVinhoNome() != null && !m.getVinhoNome().isBlank()) return m.getVinhoNome();
        PlaneamentoVinho w = m.getOrigemMoagemId() != null ? plano.get(m.getOrigemMoagemId()) : null;
        return w != null ? w.getNomeVinho() : null;
    }
}
