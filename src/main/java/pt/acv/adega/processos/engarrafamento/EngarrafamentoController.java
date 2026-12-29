package pt.acv.adega.processos.engarrafamento;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.fichas.ConsumivelRepository;
import pt.acv.adega.fichas.TipoBagInBox;
import pt.acv.adega.fichas.TipoConsumivel;
import pt.acv.adega.fichas.TipoEmbalagem;
import pt.acv.adega.fichas.TrabalhadorRepository;
import pt.acv.adega.fichas.AdegaRepository;
import pt.acv.adega.fichas.ArmazemRepository;
import pt.acv.adega.planeamento.PlaneamentoVinho;
import pt.acv.adega.processos.moagem.ProcessoMoagem;
import pt.acv.adega.processos.moagem.ProcessoMoagemRepository;
import pt.acv.adega.produtos.EstadoMosto;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;
import pt.acv.adega.produtos.VinhoEngarrafadoRepository;

import java.time.LocalDateTime;
import java.util.*;

@Controller
@RequestMapping("/processos/engarrafamento")
public class EngarrafamentoController {

    private final ProcessoEngarrafamentoRepository repo;
    private final EngarrafamentoService service;
    private final MostoRepository mostoRepo;
    private final ConsumivelRepository consumivelRepo;
    private final TrabalhadorRepository trabalhadorRepo;
    private final VinhoEngarrafadoRepository engarrafadoRepo;
    private final AdegaRepository adegaRepo;
    private final ArmazemRepository armazemRepo;
    private final ProcessoMoagemRepository moagemRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final CodigoService codigoService;

    public EngarrafamentoController(ProcessoEngarrafamentoRepository repo, EngarrafamentoService service,
                                    MostoRepository mostoRepo, ConsumivelRepository consumivelRepo,
                                    TrabalhadorRepository trabalhadorRepo, VinhoEngarrafadoRepository engarrafadoRepo,
                                    AdegaRepository adegaRepo, ArmazemRepository armazemRepo,
                                    ProcessoMoagemRepository moagemRepo,
                                    ContentorGarrafasRepository contentorRepo, ContentorBagInBoxRepository bibRepo,
                                    CodigoService codigoService) {
        this.repo = repo;
        this.service = service;
        this.mostoRepo = mostoRepo;
        this.consumivelRepo = consumivelRepo;
        this.trabalhadorRepo = trabalhadorRepo;
        this.engarrafadoRepo = engarrafadoRepo;
        this.adegaRepo = adegaRepo;
        this.armazemRepo = armazemRepo;
        this.moagemRepo = moagemRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
        this.codigoService = codigoService;
    }

    @GetMapping
    public String listar(Authentication auth, Model model) {
        model.addAttribute("processos", isAdmin(auth)
                ? repo.findAllByOrderByDataCriacaoDesc()
                : repo.findByCriadoPorOrderByDataCriacaoDesc(auth.getName()));
        model.addAttribute("admin", isAdmin(auth));
        return "processos/engarrafamento/lista";
    }

    @GetMapping("/novo")
    public String novo(Model model) {
        ProcessoEngarrafamento p = new ProcessoEngarrafamento();
        p.setDataHoraInicio(LocalDateTime.now());
        model.addAttribute("engarrafamento", p);
        preencherOpcoes(model);
        return "processos/engarrafamento/form";
    }

    @GetMapping("/{id}")
    public String detalhe(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoEngarrafamento p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/engarrafamento"; }
        model.addAttribute("engarrafamento", p);
        model.addAttribute("engarrafados", engarrafadoRepo.findByOrigemEngarrafamentoId(p.getId()));
        return "processos/engarrafamento/detalhe";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoEngarrafamento p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/engarrafamento"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Processo fechado — não editável."); return "redirect:/processos/engarrafamento/" + id; }
        model.addAttribute("engarrafamento", p);
        preencherOpcoes(model);
        return "processos/engarrafamento/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("engarrafamento") ProcessoEngarrafamento eng, BindingResult result,
                          @RequestParam(value = "distribuicaoInput", required = false) String distribuicaoInput,
                          @RequestParam(value = "origensInput", required = false) String origensInput,
                          Authentication auth, Model model, RedirectAttributes ra) {
        if (result.hasErrors()) {
            preencherOpcoes(model);
            return "processos/engarrafamento/form";
        }
        // Distribuicao das garrafas por contentor (opcional): "id:qtd,id:qtd".
        aplicarDistribuicao(eng, distribuicaoInput);
        aplicarOrigens(eng, origensInput);

        if (eng.getId() == null) {
            eng.setCodigo(codigoService.proximoCodigo(ProcessoEngarrafamento.PREFIXO));
            eng.setCriadoPor(auth.getName());
        } else {
            ProcessoEngarrafamento existente = repo.findById(eng.getId()).orElse(null);
            if (existente == null || !podeAceder(existente, auth)) {
                ra.addFlashAttribute("erro", "Sem acesso a este processo.");
                return "redirect:/processos/engarrafamento";
            }
            eng.setCriadoPor(existente.getCriadoPor());
            eng.setEstado(existente.getEstado());
            eng.setDataFecho(existente.getDataFecho());
            if (origensInput == null) {
                eng.setOrigensExtra(existente.getOrigensExtra());
                eng.setOrigensExtraDescricao(existente.getOrigensExtraDescricao());
            }
            // Mantem a distribuicao anterior se nada foi submetido agora.
            if (distribuicaoInput == null || distribuicaoInput.isBlank()) {
                eng.setDistribuicaoContentores(existente.getDistribuicaoContentores());
                eng.setContentoresDescricao(existente.getContentoresDescricao());
                if (existente.getDistribuicaoContentores() != null && eng.getNumeroGarrafas() <= 0) {
                    eng.setNumeroGarrafas(existente.getNumeroGarrafas());
                }
            }
        }
        repo.save(eng);
        ra.addFlashAttribute("sucesso", "Engarrafamento guardado: " + eng.getCodigo());
        return "redirect:/processos/engarrafamento/" + eng.getId();
    }

    /** Outras origens "mostoId:litros,..." (sem o depósito principal). */
    private void aplicarOrigens(ProcessoEngarrafamento eng, String origensInput) {
        if (origensInput == null) return;
        Long principal = eng.getVinhoGranel() != null ? eng.getVinhoGranel().getId() : null;
        StringJoiner csv = new StringJoiner(";");
        StringJoiner desc = new StringJoiner("; ");
        for (String par : origensInput.split(",")) {
            String[] kv = par.split(":");
            if (kv.length != 2) continue;
            try {
                Long mid = Long.valueOf(kv[0].trim());
                java.math.BigDecimal l = new java.math.BigDecimal(kv[1].trim());
                if (l.signum() <= 0 || mid.equals(principal)) continue;
                Mosto m = mostoRepo.findById(mid).orElse(null);
                if (m == null) continue;
                csv.add(mid + ":" + l.toPlainString());
                desc.add(m.getCodigo() + " · " + m.getLocalizacao() + " (" + l.stripTrailingZeros().toPlainString() + " L)");
            } catch (Exception ignored) { }
        }
        eng.setOrigensExtra(csv.length() > 0 ? csv.toString() : null);
        eng.setOrigensExtraDescricao(desc.length() > 0 ? desc.toString() : null);
    }

    /** Interpreta a distribuicao "id:qtd,id:qtd", define o total de unidades e a descricao. */
    private void aplicarDistribuicao(ProcessoEngarrafamento eng, String distribuicaoInput) {
        if (distribuicaoInput == null || distribuicaoInput.isBlank()) return;
        boolean bib = eng.isBagInBox();
        StringJoiner csv = new StringJoiner(";");
        StringJoiner desc = new StringJoiner("; ");
        int total = 0;
        for (String par : distribuicaoInput.split(",")) {
            String[] kv = par.split(":");
            if (kv.length != 2) continue;
            Long cid;
            int qtd;
            try { cid = Long.valueOf(kv[0].trim()); qtd = Integer.parseInt(kv[1].trim()); }
            catch (Exception ex) { continue; }
            if (qtd <= 0) continue;
            String nome;
            if (bib) {
                ContentorBagInBox c = bibRepo.findById(cid).orElse(null);
                if (c == null) continue;
                nome = c.getNome() + " (" + qtd + " unidades)";
            } else {
                ContentorGarrafas c = contentorRepo.findById(cid).orElse(null);
                if (c == null) continue;
                nome = c.getNome() + " (" + qtd + " garrafas)";
            }
            csv.add(cid + ":" + qtd);
            desc.add(nome);
            total += qtd;
        }
        if (total > 0) {
            eng.setDistribuicaoContentores(csv.toString());
            eng.setContentoresDescricao(desc.toString());
            eng.setNumeroGarrafas(total); // o total vem da distribuicao
        }
    }

    @PostMapping("/{id}/fechar")
    public String fechar(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean forcar,
                         Authentication auth, RedirectAttributes ra) {
        ProcessoEngarrafamento p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/engarrafamento"; }
        try {
            service.fechar(id, forcar);
            ra.addFlashAttribute("sucesso", "Engarrafamento fechado. Baixa de vinho, garrafas e rolhas; vinho engarrafado criado e colocado nos contentores.");
        } catch (EngarrafamentoException ex) {
            if (ex.isCapacidade()) {
                // Só um aviso de capacidade: deixa o utilizador fechar mesmo assim.
                ra.addFlashAttribute("avisoCapacidade", ex.getMessage());
            } else {
                ra.addFlashAttribute("erro", ex.getMessage());
            }
        }
        return "redirect:/processos/engarrafamento/" + id;
    }

    @PostMapping("/{id}/reabrir")
    public String reabrir(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        if (!isAdmin(auth)) { ra.addFlashAttribute("erro", "Apenas o administrador pode reabrir."); return "redirect:/processos/engarrafamento/" + id; }
        try {
            service.reabrir(id);
            ra.addFlashAttribute("sucesso", "Engarrafamento reaberto. Vinho, garrafas e rolhas repostos; engarrafado anulado.");
        } catch (EngarrafamentoException ex) {
            ra.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/processos/engarrafamento/" + id;
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        ProcessoEngarrafamento p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/engarrafamento"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Reabra o processo antes de o eliminar (para repor stocks/vinho)."); return "redirect:/processos/engarrafamento/" + id; }
        repo.delete(p);
        ra.addFlashAttribute("sucesso", "Engarrafamento eliminado.");
        return "redirect:/processos/engarrafamento";
    }

    private void preencherOpcoes(Model model) {
        model.addAttribute("garrafas", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.GARRAFA));
        model.addAttribute("rolhas", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.ROLHA));
        model.addAttribute("trabalhadores", trabalhadorRepo.findByAtivoTrueOrderByNomeAsc());
        // Locais possiveis: adegas e armazens.
        List<Map<String, Object>> locais = new ArrayList<>();
        adegaRepo.findAllByOrderByNomeAsc().forEach(a -> {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("ref", "ADEGA:" + a.getId()); l.put("nome", "Adega " + a.getNome()); locais.add(l);
        });
        armazemRepo.findAllByOrderByNomeAsc().forEach(a -> {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("ref", "ARMAZEM:" + a.getId()); l.put("nome", "Armazém " + a.getNome()); locais.add(l);
        });
        model.addAttribute("locais", locais);

        // Vinhos prontos a granel (nao certificados nao e requisito aqui), por adega + vinho.
        Map<Long, PlaneamentoVinho> moagemPlano = new HashMap<>();
        for (ProcessoMoagem mo : moagemRepo.findAll()) {
            if (mo.getPlano() != null) moagemPlano.put(mo.getId(), mo.getPlano());
        }
        // Agrupa pelo NOME do vinho, e nao pelo planeamento: assim o vinho
        // comprado por fora (que nao tem moagem nem plano) tambem aparece.
        Set<String> nomes = new LinkedHashSet<>();
        List<Map<String, Object>> granel = new ArrayList<>();
        for (Mosto m : mostoRepo.findByEstadoOrderByDataProducaoDesc(EstadoMosto.VINHO_GRANEL)) {
            // O vinho pode estar numa adega ou num armazem: agrupa-se por local.
            String localRef = null;
            String local = m.getLocalizacao();
            if (m.getTalha() != null && m.getTalha().getAdega() != null) {
                localRef = "ADEGA:" + m.getTalha().getAdega().getId();
                local = "Talha " + m.getTalha().getIdentificacao();
            } else if (m.getDeposito() != null) {
                local = "Depósito " + m.getDeposito().getIdentificacao();
                if (!m.getDeposito().getLocalRef().isEmpty()) localRef = m.getDeposito().getLocalRef();
            }
            PlaneamentoVinho w = m.getOrigemMoagemId() != null ? moagemPlano.get(m.getOrigemMoagemId()) : null;
            String nome = m.getVinhoNome() != null && !m.getVinhoNome().isBlank()
                    ? m.getVinhoNome()
                    : (w != null ? w.getNomeVinho() : null);
            if (nome == null || nome.isBlank()) nome = "(vinho sem nome)";
            nomes.add(nome);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.getId());
            // Sem adega (ex.: deposito num armazem) fica a 0: aparece quando nao
            // se filtra por adega, em vez de desaparecer.
            row.put("localRef", localRef == null ? "" : localRef);
            row.put("vinho", nome);
            row.put("label", m.getCodigo() + " · " + local + " · " + (m.getLitros() == null ? "0" : m.getLitros().toPlainString()) + " L");
            granel.add(row);
        }
        List<Map<String, Object>> vinhos = new ArrayList<>();
        for (String n : nomes) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", n);      // o proprio nome e' a chave
            v.put("nome", n);
            vinhos.add(v);
        }
        model.addAttribute("vinhos", vinhos);
        model.addAttribute("granelDisponivel", granel);

        // Contentores com espaco livre, para distribuir as garrafas.
        List<Map<String, Object>> contentores = new ArrayList<>();
        for (ContentorGarrafas c : contentorRepo.findAllByOrderByNomeAsc()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("label", c.getCodigo() + " · " + c.getNome() + " · " + c.getLocalizacao()
                    + " · livre " + c.getEspacoLivre() + "/" + c.getCapacidadeGarrafas());
            row.put("localRef", localRef(c.getAdega(), c.getArmazem()));
            contentores.add(row);
        }
        model.addAttribute("contentores", contentores);

        // Paletes/contentores de bag-in-box, para o mesmo efeito.
        List<Map<String, Object>> bibs = new ArrayList<>();
        for (ContentorBagInBox c : bibRepo.findAllByOrderByNomeAsc()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("localRef", localRef(c.getAdega(), c.getArmazem()));
            row.put("label", c.getCodigo() + " · " + c.getNome() + " · " + c.getTipoBag().getDescricao()
                    + " · " + c.getLocalizacao() + " · livre " + c.getEspacoLivre() + "/" + c.getCapacidadeUnidades());
            bibs.add(row);
        }
        model.addAttribute("contentoresBib", bibs);
        model.addAttribute("tiposEmbalagem", TipoEmbalagem.values());
        model.addAttribute("tiposBag", TipoBagInBox.values());
    }

    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("ROLE_ADMIN"));
    }

    private boolean podeAceder(ProcessoEngarrafamento p, Authentication auth) {
        return isAdmin(auth) || auth.getName().equals(p.getCriadoPor());
    }

    /** "ADEGA:id" / "ARMAZEM:id" do contentor, para o formulario mostrar so' os do local escolhido. */
    private static String localRef(pt.acv.adega.fichas.Adega adega, pt.acv.adega.fichas.Armazem armazem) {
        if (armazem != null) return "ARMAZEM:" + armazem.getId();
        if (adega != null) return "ADEGA:" + adega.getId();
        return "";
    }
}
