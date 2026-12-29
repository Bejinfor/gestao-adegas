package pt.acv.adega.processos.rotulagem;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.fichas.AdegaRepository;
import pt.acv.adega.fichas.ArmazemRepository;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.fichas.ConsumivelRepository;
import pt.acv.adega.fichas.TipoConsumivel;
import pt.acv.adega.fichas.TrabalhadorRepository;
import pt.acv.adega.produtos.VinhoEngarrafado;
import pt.acv.adega.produtos.VinhoEngarrafadoRepository;

import java.time.LocalDateTime;
import java.util.*;

@Controller
@RequestMapping("/processos/rotulagem")
public class RotulagemController {

    private final ProcessoRotulagemRepository repo;
    private final RotulagemService service;
    private final VinhoEngarrafadoRepository engarrafadoRepo;
    private final ConsumivelRepository consumivelRepo;
    private final TrabalhadorRepository trabalhadorRepo;
    private final AdegaRepository adegaRepo;
    private final ArmazemRepository armazemRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final CodigoService codigoService;

    public RotulagemController(ProcessoRotulagemRepository repo, RotulagemService service,
                              VinhoEngarrafadoRepository engarrafadoRepo, ConsumivelRepository consumivelRepo,
                              TrabalhadorRepository trabalhadorRepo, AdegaRepository adegaRepo, ArmazemRepository armazemRepo,
                               ContentorGarrafasRepository contentorRepo, ContentorBagInBoxRepository bibRepo,
                              CodigoService codigoService) {
        this.repo = repo;
        this.service = service;
        this.engarrafadoRepo = engarrafadoRepo;
        this.consumivelRepo = consumivelRepo;
        this.trabalhadorRepo = trabalhadorRepo;
        this.adegaRepo = adegaRepo;
        this.armazemRepo = armazemRepo;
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
        return "processos/rotulagem/lista";
    }

    @GetMapping("/nova")
    public String nova(Model model) {
        ProcessoRotulagem p = new ProcessoRotulagem();
        p.setDataHoraInicio(LocalDateTime.now());
        model.addAttribute("rotulagem", p);
        preencherOpcoes(model);
        return "processos/rotulagem/form";
    }

    @GetMapping("/{id}")
    public String detalhe(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoRotulagem p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/rotulagem"; }
        model.addAttribute("rotulagem", p);
        // De que contentores sairam as garrafas, com o nome (e nao so' o codigo).
        java.util.List<String> saida = new java.util.ArrayList<>();
        if (p.getSaidaContentores() != null) {
            for (String par : p.getSaidaContentores().split(";")) {
                String[] kv = par.split(":");
                if (kv.length != 2) continue;
                try {
                    contentorRepo.findById(Long.valueOf(kv[0].trim())).ifPresent(c ->
                            saida.add(c.getNome() + " (" + c.getCodigo() + "): " + kv[1].trim() + " garrafas"));
                } catch (NumberFormatException ignored) { }
            }
        }
        model.addAttribute("saidaContentores", saida);
        return "processos/rotulagem/detalhe";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoRotulagem p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/rotulagem"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Processo fechado — não editável."); return "redirect:/processos/rotulagem/" + id; }
        model.addAttribute("rotulagem", p);
        preencherOpcoes(model);
        return "processos/rotulagem/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("rotulagem") ProcessoRotulagem rot, BindingResult result,
                          Authentication auth, Model model, RedirectAttributes ra) {
        aplicarLocal(rot);
        if (result.hasErrors()) {
            preencherOpcoes(model);
            return "processos/rotulagem/form";
        }
        if (rot.getId() == null) {
            rot.setCodigo(codigoService.proximoCodigo(ProcessoRotulagem.PREFIXO));
            rot.setCriadoPor(auth.getName());
        } else {
            ProcessoRotulagem existente = repo.findById(rot.getId()).orElse(null);
            if (existente == null || !podeAceder(existente, auth)) {
                ra.addFlashAttribute("erro", "Sem acesso a este processo.");
                return "redirect:/processos/rotulagem";
            }
            rot.setCriadoPor(existente.getCriadoPor());
            rot.setEstado(existente.getEstado());
            rot.setDataFecho(existente.getDataFecho());
        }
        repo.save(rot);
        ra.addFlashAttribute("sucesso", "Rotulagem guardada: " + rot.getCodigo());
        return "redirect:/processos/rotulagem/" + rot.getId();
    }

    @PostMapping("/{id}/fechar")
    public String fechar(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        ProcessoRotulagem p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/rotulagem"; }
        try {
            service.fechar(id);
            ra.addFlashAttribute("sucesso", "Rotulagem fechada. Baixa de rótulos/cápsulas/caixas; garrafas rotuladas e enviadas para o comercial.");
        } catch (RotulagemException ex) {
            ra.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/processos/rotulagem/" + id;
    }

    @PostMapping("/{id}/reabrir")
    public String reabrir(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        if (!isAdmin(auth)) { ra.addFlashAttribute("erro", "Apenas o administrador pode reabrir."); return "redirect:/processos/rotulagem/" + id; }
        try {
            service.reabrir(id);
            ra.addFlashAttribute("sucesso", "Rotulagem reaberta. Stocks repostos; vinho já não está rotulado.");
        } catch (RotulagemException ex) {
            ra.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/processos/rotulagem/" + id;
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        ProcessoRotulagem p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/rotulagem"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Reabra o processo antes de o eliminar (para repor stocks)."); return "redirect:/processos/rotulagem/" + id; }
        repo.delete(p);
        ra.addFlashAttribute("sucesso", "Rotulagem eliminada.");
        return "redirect:/processos/rotulagem";
    }

    private void preencherOpcoes(Model model) {
        List<VinhoEngarrafado> naoRotulados = engarrafadoRepo.findByRotuladoFalseOrderByDataProducaoDesc();
        model.addAttribute("engarrafados", naoRotulados);
        model.addAttribute("rotulos", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.ROTULO));
        model.addAttribute("capsulas", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.CAPSULA));
        model.addAttribute("caixas", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.CAIXA));
        model.addAttribute("etiquetas", consumivelRepo.findByTipoOrderByDescricaoAsc(TipoConsumivel.ETIQUETA));
        model.addAttribute("trabalhadores", trabalhadorRepo.findByAtivoTrueOrderByNomeAsc());

        // Onde é que cada vinho engarrafado está (garrafas e bag-in-box) e a que
        // local pertence — para o formulário guiar por local → nome do vinho →
        // vinhos disponíveis para rotular.
        Map<Long, List<String>> contentoresPorEngarrafado = new LinkedHashMap<>();
        // Com que nomes cada vinho engarrafado pode ser rotulado: o proprio e os
        // permitidos nos contentores onde esta.
        Map<Long, List<String>> nomesRotulagem = new LinkedHashMap<>();
        Map<String, String> nomesLocais = new LinkedHashMap<>();
        Map<String, Map<String, List<Map<String, Object>>>> porLocalEVinho = new LinkedHashMap<>();

        for (VinhoEngarrafado v : naoRotulados) {
            List<String> onde = new ArrayList<>();
            Set<String> locaisDoVinho = new LinkedHashSet<>();
            int unidades = 0;
            Set<String> nomesPermitidos = new LinkedHashSet<>();
            if (v.getNome() != null) nomesPermitidos.add(v.getNome());
            List<String> nomesContentores = new ArrayList<>();

            for (ContentorGarrafas c : contentorRepo.findByVinhoEngarrafadoIdOrderByNomeAsc(v.getId())) {
                if (c.getGarrafasAtuais() <= 0) continue;
                onde.add(c.getNome() + " (" + c.getCodigo() + ") · " + c.getLocalizacao()
                        + " · " + c.getGarrafasAtuais() + " garrafas");
                nomesPermitidos.addAll(c.getListaVinhosRotulagem());
                nomesContentores.add(c.getNome());
                String ref = c.getArmazem() != null ? "ARMAZEM:" + c.getArmazem().getId()
                        : (c.getAdega() != null ? "ADEGA:" + c.getAdega().getId() : null);
                if (ref != null) { locaisDoVinho.add(ref); nomesLocais.putIfAbsent(ref, c.getLocalizacao()); }
                unidades += c.getGarrafasAtuais();
            }
            for (ContentorBagInBox c : bibRepo.findByVinhoEmbaladoIdOrderByNomeAsc(v.getId())) {
                if (c.getUnidadesAtuais() <= 0) continue;
                onde.add(c.getCodigo() + " · " + c.getNome() + " · " + c.getLocalizacao()
                        + " · " + c.getUnidadesAtuais() + " unidades (bag-in-box)");
                String ref = c.getArmazem() != null ? "ARMAZEM:" + c.getArmazem().getId()
                        : (c.getAdega() != null ? "ADEGA:" + c.getAdega().getId() : null);
                if (ref != null) { locaisDoVinho.add(ref); nomesLocais.putIfAbsent(ref, c.getLocalizacao()); }
                unidades += c.getUnidadesAtuais();
            }
            contentoresPorEngarrafado.put(v.getId(), onde);
            nomesRotulagem.put(v.getId(), new ArrayList<>(nomesPermitidos));

            String nome = v.getNome() != null ? v.getNome() : v.getCodigo();
            Map<String, Object> linha = new LinkedHashMap<>();
            linha.put("id", v.getId());
            linha.put("label", v.getCodigo() + " · " + nome + " · " + unidades + " por rotular"
                    + (nomesContentores.isEmpty() ? "" : " (" + String.join(", ", nomesContentores) + ")"));
            for (String ref : locaisDoVinho) {
                porLocalEVinho.computeIfAbsent(ref, k -> new LinkedHashMap<>())
                        .computeIfAbsent(nome, k -> new ArrayList<>()).add(linha);
            }
        }
        model.addAttribute("contentoresPorEngarrafado", contentoresPorEngarrafado);
        model.addAttribute("nomesRotulagem", nomesRotulagem);
        model.addAttribute("porLocalEVinho", porLocalEVinho);

        List<Map<String, Object>> locais = new ArrayList<>();
        for (Map.Entry<String, String> e : nomesLocais.entrySet()) {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("ref", e.getKey());
            l.put("nome", e.getValue());
            locais.add(l);
        }
        model.addAttribute("locais", locais);
    }

    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("ROLE_ADMIN"));
    }

    private boolean podeAceder(ProcessoRotulagem p, Authentication auth) {
        return isAdmin(auth) || auth.getName().equals(p.getCriadoPor());
    }

    /** Poe a adega ou o armazem a partir da referencia "ADEGA:id"/"ARMAZEM:id". */
    private void aplicarLocal(ProcessoRotulagem p) {
        String ref = p.getLocalRef();
        p.setAdega(null);
        p.setArmazem(null);
        if (ref == null || !ref.contains(":")) return;
        String[] partes = ref.split(":", 2);
        Long id;
        try { id = Long.valueOf(partes[1].trim()); } catch (Exception e) { return; }
        if ("ADEGA".equals(partes[0])) adegaRepo.findById(id).ifPresent(p::setAdega);
        else if ("ARMAZEM".equals(partes[0])) armazemRepo.findById(id).ifPresent(p::setArmazem);
    }
}
