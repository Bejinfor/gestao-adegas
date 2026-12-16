package pt.acv.adega.tratamentos;

import org.springframework.stereotype.Service;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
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
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;

    /** Nome usado quando o recipiente tem vinho mas não há ficha (ou a ficha não tem nome). */
    static final String SEM_FICHA = "Sem ficha de vinho";
    static final String SEM_NOME = "Vinho sem nome";
    static final String SEM_VINHO = "Sem vinho registado";
    private static final String SEM_LOCAL_REF = "SEM_LOCAL";

    public LocalizacaoVinhoService(MostoRepository mostoRepo, ProcessoMoagemRepository moagemRepo,
                                   TalhaRepository talhaRepo, DepositoRepository depositoRepo,
                                   ContentorGarrafasRepository contentorRepo, ContentorBagInBoxRepository bibRepo) {
        this.mostoRepo = mostoRepo;
        this.moagemRepo = moagemRepo;
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
    }

    /**
     * Estrutura por categoria: MOSTO (fermentação/atesto) e GRANEL. Os
     * recipientes com litros mas sem ficha de vinho entram também, para se
     * poderem analisar: talhas na fase de mosto, depósitos na fase a granel.
     */
    public Map<String, Object> dadosPorCategoria() {
        return porCategoria(false);
    }

    /**
     * Para as análises: o mesmo, mais o vinho engarrafado (contentores de
     * garrafas e paletes bag-in-box) e TODAS as talhas/depósitos, mesmo os que
     * o sistema julga vazios — para nunca faltar um recipiente a analisar só
     * porque o volume ficou mal registado.
     */
    public Map<String, Object> dadosParaAnalises() {
        Map<String, Object> out = porCategoria(true);
        out.put(CategoriaVinho.GARRAFA.name(), engarrafado());
        return out;
    }

    private Map<String, Object> porCategoria(boolean incluirVazios) {
        Set<String> comFicha = new HashSet<>();
        for (Mosto m : mostoRepo.findAll()) {
            if (m.getLitros() == null || m.getLitros().signum() <= 0) continue;
            if (m.getTalha() != null) comFicha.add("T" + m.getTalha().getId());
            if (m.getDeposito() != null) comFicha.add("D" + m.getDeposito().getId());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(CategoriaVinho.MOSTO.name(), dados(List.of(EstadoMosto.EM_FERMENTACAO, EstadoMosto.ATESTADO), comFicha, true, incluirVazios));
        out.put(CategoriaVinho.GRANEL.name(), dados(List.of(EstadoMosto.VINHO_GRANEL), comFicha, false, incluirVazios));
        return out;
    }

    /** Para um conjunto de estados, agrega adegas, vinhos por adega e recipientes por (adega|vinho). */
    private Map<String, Object> dados(List<EstadoMosto> estados, Set<String> comFicha, boolean talhasSemFicha,
                                      boolean incluirVazios) {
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

        // Recipientes com vinho registado só no volume (sem ficha de mosto/vinho)
        // e, se pedido, também os que parecem vazios.
        if (talhasSemFicha) {
            for (Talha t : talhaRepo.findAll()) {
                if (comFicha.contains("T" + t.getId())) continue;
                boolean tem = temLitros(t.getVolumeAtualLitros());
                if (!tem && !incluirVazios) continue;
                String localRef = talhaLocalRef(t);
                adegaNomes.putIfAbsent(localRef, talhaLocalNome(t));
                adicionar(vinhosTmp, recipientes, localRef, tem ? SEM_FICHA : SEM_VINHO, "Talha " + t.getIdentificacao(),
                        t.getCodigo(), t.getVolumeAtualLitros());
            }
        } else {
            for (Deposito d : depositoRepo.findAll()) {
                if (comFicha.contains("D" + d.getId())) continue;
                boolean tem = temLitros(d.getVolumeAtualLitros());
                if (!tem && !incluirVazios) continue;
                String localRef = depositoLocalRef(d);
                adegaNomes.putIfAbsent(localRef, depositoLocalNome(d));
                adicionar(vinhosTmp, recipientes, localRef, tem ? SEM_FICHA : SEM_VINHO, "Depósito " + d.getIdentificacao(),
                        d.getCodigo(), d.getVolumeAtualLitros());
            }
        }

        return estrutura(adegaNomes, vinhosTmp, recipientes);
    }

    /** Vinho engarrafado: contentores de garrafas e paletes bag-in-box com vinho. */
    private Map<String, Object> engarrafado() {
        Map<String, String> adegaNomes = new LinkedHashMap<>();
        Map<String, LinkedHashSet<String>> vinhosTmp = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> recipientes = new LinkedHashMap<>();
        for (ContentorGarrafas c : contentorRepo.findAll()) {
            if (c.getGarrafasAtuais() <= 0) continue;
            String localRef = contentorLocalRef(c.getAdega(), c.getArmazem());
            adegaNomes.putIfAbsent(localRef, localRef.equals(SEM_LOCAL_REF) ? "Sem adega/armazém" : c.getLocalizacao());
            String nome = c.getVinhoNome() != null && !c.getVinhoNome().isBlank() ? c.getVinhoNome() : SEM_NOME;
            Map<String, Object> r = adicionar(vinhosTmp, recipientes, localRef, nome, "Contentor " + c.getNome(),
                    c.getCodigo(), null);
            r.put("quantidade", c.getGarrafasAtuais() + " garrafas");
        }
        for (ContentorBagInBox c : bibRepo.findAll()) {
            if (c.getUnidadesAtuais() <= 0) continue;
            String localRef = contentorLocalRef(c.getAdega(), c.getArmazem());
            adegaNomes.putIfAbsent(localRef, localRef.equals(SEM_LOCAL_REF) ? "Sem adega/armazém" : c.getLocalizacao());
            String nome = c.getVinhoNome() != null && !c.getVinhoNome().isBlank() ? c.getVinhoNome() : SEM_NOME;
            Map<String, Object> r = adicionar(vinhosTmp, recipientes, localRef, nome, "Palete bag-in-box " + c.getNome(),
                    c.getCodigo(), c.getLitrosAtuais());
            r.put("quantidade", c.getUnidadesAtuais() + " unid. (" + c.getLitrosAtuais().toPlainString() + " L)");
        }
        return estrutura(adegaNomes, vinhosTmp, recipientes);
    }

    private static String contentorLocalRef(pt.acv.adega.fichas.Adega adega, pt.acv.adega.fichas.Armazem armazem) {
        if (armazem != null) return "ARMAZEM:" + armazem.getId();
        if (adega != null) return "ADEGA:" + adega.getId();
        return SEM_LOCAL_REF;
    }

    private static Map<String, Object> estrutura(Map<String, String> adegaNomes,
                                                 Map<String, LinkedHashSet<String>> vinhosTmp,
                                                 Map<String, List<Map<String, Object>>> recipientes) {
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

    private static Map<String, Object> adicionar(Map<String, LinkedHashSet<String>> vinhosTmp,
                                  Map<String, List<Map<String, Object>>> recipientes,
                                  String localRef, String nome, String local, String codigo, BigDecimal litros) {
        vinhosTmp.computeIfAbsent(localRef, k -> new LinkedHashSet<>()).add(nome);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("local", local);
        r.put("codigo", codigo);
        r.put("litros", litros == null ? "0" : litros.toPlainString());
        r.put("vinho", nome);
        recipientes.computeIfAbsent(localRef + "|" + nome, k -> new ArrayList<>()).add(r);
        return r;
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
