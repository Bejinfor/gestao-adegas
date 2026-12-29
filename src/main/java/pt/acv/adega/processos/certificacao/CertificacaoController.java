package pt.acv.adega.processos.certificacao;

import jakarta.validation.Valid;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.fichas.AdegaRepository;
import pt.acv.adega.fichas.ArmazemRepository;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.fichas.Vinho;
import pt.acv.adega.fichas.VinhoRepository;
import pt.acv.adega.fichas.ContentorService;
import pt.acv.adega.fichas.TipoEmbalagem;
import pt.acv.adega.fichas.TrabalhadorRepository;
import pt.acv.adega.planeamento.PlaneamentoVinho;
import pt.acv.adega.processos.loteamento.Loteamento;
import pt.acv.adega.processos.loteamento.LoteamentoRepository;
import pt.acv.adega.processos.moagem.ProcessoMoagem;
import pt.acv.adega.processos.moagem.ProcessoMoagemRepository;
import pt.acv.adega.produtos.EstadoMosto;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;
import pt.acv.adega.produtos.VinhoEngarrafado;
import pt.acv.adega.produtos.VinhoEngarrafadoRepository;

import java.time.LocalDateTime;
import java.util.*;

@Controller
@RequestMapping("/processos/certificacao")
public class CertificacaoController {

    private final ProcessoCertificacaoRepository repo;
    private final CertificacaoService service;
    private final MostoRepository mostoRepo;
    private final VinhoEngarrafadoRepository engarrafadoRepo;
    private final AdegaRepository adegaRepo;
    private final ProcessoMoagemRepository moagemRepo;
    private final LoteamentoRepository loteRepo;
    private final ContentorService contentorService;
    private final TrabalhadorRepository trabalhadorRepo;
    private final CodigoService codigoService;
    private final ArmazemRepository armazemRepo;
    private final ContentorGarrafasRepository garrafasRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final VinhoRepository vinhoRepo;

    public CertificacaoController(ProcessoCertificacaoRepository repo, CertificacaoService service,
                                  MostoRepository mostoRepo, VinhoEngarrafadoRepository engarrafadoRepo,
                                  AdegaRepository adegaRepo, ProcessoMoagemRepository moagemRepo,
                                  LoteamentoRepository loteRepo, ContentorService contentorService,
                                  TrabalhadorRepository trabalhadorRepo, CodigoService codigoService,
                                  ArmazemRepository armazemRepo, ContentorGarrafasRepository garrafasRepo,
                                  ContentorBagInBoxRepository bibRepo, VinhoRepository vinhoRepo) {
        this.repo = repo;
        this.service = service;
        this.mostoRepo = mostoRepo;
        this.engarrafadoRepo = engarrafadoRepo;
        this.adegaRepo = adegaRepo;
        this.moagemRepo = moagemRepo;
        this.loteRepo = loteRepo;
        this.contentorService = contentorService;
        this.trabalhadorRepo = trabalhadorRepo;
        this.codigoService = codigoService;
        this.armazemRepo = armazemRepo;
        this.garrafasRepo = garrafasRepo;
        this.bibRepo = bibRepo;
        this.vinhoRepo = vinhoRepo;
    }

    @GetMapping
    public String listar(Authentication auth, Model model) {
        model.addAttribute("processos", isAdmin(auth)
                ? repo.findAllByOrderByDataCriacaoDesc()
                : repo.findByCriadoPorOrderByDataCriacaoDesc(auth.getName()));
        model.addAttribute("admin", isAdmin(auth));
        return "processos/certificacao/lista";
    }

    @GetMapping("/nova")
    public String nova(Model model) {
        ProcessoCertificacao p = new ProcessoCertificacao();
        p.setDataHoraInicio(LocalDateTime.now());
        model.addAttribute("cert", p);
        preencherOpcoes(model);
        return "processos/certificacao/form";
    }

    @GetMapping("/{id}")
    public String detalhe(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/certificacao"; }
        model.addAttribute("cert", p);
        return "processos/certificacao/detalhe";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/certificacao"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Processo fechado — não editável."); return "redirect:/processos/certificacao/" + id; }
        model.addAttribute("cert", p);
        preencherOpcoes(model);
        return "processos/certificacao/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("cert") ProcessoCertificacao cert, BindingResult result,
                          @RequestParam(value = "certificadoFicheiro", required = false) MultipartFile certificadoFicheiro,
                          Authentication auth, Model model, RedirectAttributes ra) {
        if (result.hasErrors()) {
            preencherOpcoes(model);
            return "processos/certificacao/form";
        }
        // Mosto e granel certificam-se nas talhas/depositos; o engarrafado nos contentores.
        boolean granel = cert.getAlvo() != null && cert.getAlvo().isRecipiente();
        boolean selecaoFeita = false;

        if (granel && cert.getItemIds() != null && !cert.getItemIds().isEmpty()) {
            // A granel: depósitos/talhas escolhidos + amostra CVR/IVV.
            StringJoiner ids = new StringJoiner(",");
            StringJoiner desc = new StringJoiner("; ");
            for (Long itemId : cert.getItemIds()) {
                boolean amostra = itemId.equals(cert.getAmostraId());
                Mosto m = mostoRepo.findById(itemId).orElse(null);
                if (m != null) { ids.add(String.valueOf(itemId)); desc.add(m.getCodigo() + " · " + m.getLocalizacao() + (amostra ? " (amostra)" : "")); }
            }
            cert.setItensIdsCsv(ids.length() > 0 ? ids.toString() : null);
            cert.setItensDescricao(desc.length() > 0 ? desc.toString() : null);
            cert.setEngarrafado(null);
            cert.setContentorId(null);
            cert.setContentoresIdsCsv(null);
            cert.setContentorDescricao(null);
            cert.setVinhoGranel(cert.getAmostraId() != null ? mostoRepo.findById(cert.getAmostraId()).orElse(null) : null);
            selecaoFeita = ids.length() > 0;
        } else if (!granel && ((cert.getContentorIds() != null && !cert.getContentorIds().isEmpty())
                || cert.getContentorId() != null)) {
            // Engarrafado: escolhe-se o vinho e marcam-se os contentores a certificar;
            // um deles e' o de onde saem as amostras — e esse e' sempre certificado,
            // mesmo que so' se tenha escolhido "amostras daqui".
            TipoEmbalagem tipo = cert.getTipoEmbalagem() != null ? cert.getTipoEmbalagem() : TipoEmbalagem.GARRAFA;
            List<Long> pedidos = cert.getContentorIds() != null ? cert.getContentorIds() : List.of();
            LinkedHashSet<Long> juntos = new LinkedHashSet<>();
            if (cert.getContentorId() != null) juntos.add(cert.getContentorId());
            juntos.addAll(pedidos);
            List<Long> marcados = new ArrayList<>(juntos);
            Long amostra = cert.getContentorId() != null ? cert.getContentorId() : marcados.get(0);
            StringJoiner ids = new StringJoiner(",");
            StringJoiner desc = new StringJoiner("; ");
            for (Long cid : marcados) {
                ContentorService.Opcao c = contentorService.procurar(tipo, cid);
                if (c == null) continue;
                ids.add(String.valueOf(cid));
                desc.add(c.label() + (cid.equals(amostra) ? " (amostras)" : ""));
            }
            ContentorService.Opcao a = contentorService.procurar(tipo, amostra);
            if (ids.length() > 0 && a != null) {
                Long vegId = contentorService.vinhoDe(tipo, amostra);
                VinhoEngarrafado v = vegId != null ? engarrafadoRepo.findById(vegId).orElse(null) : null;
                cert.setVinhoGranel(null);
                cert.setEngarrafado(v);
                cert.setItensIdsCsv(null);  // o fecho certifica os contentores marcados
                cert.setContentoresIdsCsv(ids.toString());
                cert.setContentorId(amostra);
                cert.setContentorDescricao(desc.toString());
                String vinho = a.vinhoNome() != null ? a.vinhoNome() : (v != null ? v.getNome() : "Vinho do contentor");
                cert.setItensDescricao(vinho + " · " + marcados.size() + " contentor(es) · "
                        + cert.getGarrafasCertificacao() + " " + tipo.getUnidade()
                        + " p/ certificação (amostras de " + a.nome() + ")");
                selecaoFeita = true;
            }
        }

        if (cert.getId() == null) {
            cert.setCodigo(codigoService.proximoCodigo(ProcessoCertificacao.PREFIXO));
            cert.setCriadoPor(auth.getName());
        } else {
            ProcessoCertificacao existente = repo.findById(cert.getId()).orElse(null);
            if (existente == null || !podeAceder(existente, auth)) {
                ra.addFlashAttribute("erro", "Sem acesso a este processo.");
                return "redirect:/processos/certificacao";
            }
            cert.setCriadoPor(existente.getCriadoPor());
            cert.setEstado(existente.getEstado());
            cert.setDataFecho(existente.getDataFecho());
            // Mantém a seleção anterior se nada foi submetido agora.
            if (!selecaoFeita) {
                cert.setItensIdsCsv(existente.getItensIdsCsv());
                cert.setItensDescricao(existente.getItensDescricao());
                cert.setVinhoGranel(existente.getVinhoGranel());
                cert.setEngarrafado(existente.getEngarrafado());
                cert.setContentorId(existente.getContentorId());
                cert.setContentoresIdsCsv(existente.getContentoresIdsCsv());
                cert.setContentorDescricao(existente.getContentorDescricao());
            }
            // Mantém o PDF já guardado se não vier ficheiro novo.
            cert.setCertificadoPdf(existente.getCertificadoPdf());
            cert.setCertificadoPdfNome(existente.getCertificadoPdfNome());
            cert.setCertificadoPdfTipo(existente.getCertificadoPdfTipo());
        }

        // Novo PDF (substitui o anterior, se houver).
        if (certificadoFicheiro != null && !certificadoFicheiro.isEmpty()) {
            try {
                cert.setCertificadoPdf(certificadoFicheiro.getBytes());
                cert.setCertificadoPdfNome(certificadoFicheiro.getOriginalFilename());
                cert.setCertificadoPdfTipo(certificadoFicheiro.getContentType());
            } catch (java.io.IOException e) {
                ra.addFlashAttribute("erro", "Não foi possível ler o ficheiro do certificado.");
                return "redirect:/processos/certificacao";
            }
        }

        // As descricoes sao so' para ler: se passarem do tamanho da coluna, cortam-se.
        cert.setItensDescricao(limitar(cert.getItensDescricao(), 2000));
        cert.setContentorDescricao(limitar(cert.getContentorDescricao(), 2000));
        repo.save(cert);
        ra.addFlashAttribute("sucesso", "Certificação guardada: " + cert.getCodigo());
        return "redirect:/processos/certificacao/" + cert.getId();
    }

    @GetMapping("/{id}/certificado")
    public ResponseEntity<ByteArrayResource> descarregarCertificado(@PathVariable Long id, Authentication auth) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth) || !p.isTemPdf()) return ResponseEntity.notFound().build();
        String nome = p.getCertificadoPdfNome() != null ? p.getCertificadoPdfNome() : ("certificado-" + p.getCodigo() + ".pdf");
        MediaType tipo = p.getCertificadoPdfTipo() != null
                ? MediaType.parseMediaType(p.getCertificadoPdfTipo()) : MediaType.APPLICATION_PDF;
        return ResponseEntity.ok()
                .contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(nome).build().toString())
                .body(new ByteArrayResource(p.getCertificadoPdf()));
    }

    /**
     * Litros certificados: pode preencher-se a qualquer momento, mesmo com a
     * certificacao fechada (para as que foram registadas antes deste campo).
     */
    @PostMapping("/{id}/litros")
    public String guardarLitros(@PathVariable Long id, @RequestParam(required = false) java.math.BigDecimal litros,
                                Authentication auth, RedirectAttributes ra) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/certificacao"; }
        if (litros != null && litros.signum() < 0) {
            ra.addFlashAttribute("erro", "Os litros não podem ser negativos.");
        } else {
            p.setLitrosCertificados(litros);
            repo.save(p);
            ra.addFlashAttribute("sucesso", "Litros certificados guardados: " + (litros != null ? litros.toPlainString() + " L" : "—"));
        }
        return "redirect:/processos/certificacao/" + id;
    }

    @PostMapping("/{id}/fechar")
    public String fechar(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/certificacao"; }
        try {
            service.fechar(id);
            ra.addFlashAttribute("sucesso", "Certificação fechada. Resultado registado no produto.");
        } catch (CertificacaoException ex) {
            ra.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/processos/certificacao/" + id;
    }

    @PostMapping("/{id}/reabrir")
    public String reabrir(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        if (!isAdmin(auth)) { ra.addFlashAttribute("erro", "Apenas o administrador pode reabrir."); return "redirect:/processos/certificacao/" + id; }
        try {
            service.reabrir(id);
            ra.addFlashAttribute("sucesso", "Certificação reaberta. Marcação anulada no produto.");
        } catch (CertificacaoException ex) {
            ra.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/processos/certificacao/" + id;
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        ProcessoCertificacao p = repo.findById(id).orElse(null);
        if (p == null || !podeAceder(p, auth)) { ra.addFlashAttribute("erro", "Sem acesso a este processo."); return "redirect:/processos/certificacao"; }
        if (!p.isAberto()) { ra.addFlashAttribute("erro", "Reabra antes de eliminar (para anular a marcação)."); return "redirect:/processos/certificacao/" + id; }
        repo.delete(p);
        ra.addFlashAttribute("sucesso", "Certificação eliminada.");
        return "redirect:/processos/certificacao";
    }

    private void preencherOpcoes(Model model) {
        model.addAttribute("alvos", AlvoCertificacao.values());
        model.addAttribute("resultados", ResultadoCertificacao.values());
        model.addAttribute("trabalhadores", trabalhadorRepo.findByAtivoTrueOrderByNomeAsc());
        model.addAttribute("adegas", adegaRepo.findAllByOrderByNomeAsc());

        // Rotulo "Nome — Tipo — Ano" de cada vinho da tabela, pela designacao.
        Map<String, String> rotulos = new HashMap<>();
        for (Vinho v : vinhoRepo.findAll()) rotulos.put(v.getDesignacao(), v.getRotulo());

        // Locais: adegas e armazens (o vinho a granel tambem esta nos armazens).
        List<Map<String, Object>> locais = new ArrayList<>();
        adegaRepo.findAllByOrderByNomeAsc().forEach(a -> locais.add(Map.of("ref", "ADEGA:" + a.getId(), "nome", "Adega " + a.getNome())));
        armazemRepo.findAllByOrderByNomeAsc().forEach(a -> locais.add(Map.of("ref", "ARMAZEM:" + a.getId(), "nome", "Armazém " + a.getNome())));
        model.addAttribute("locais", locais);

        // MOSTO e GRANEL: talhas/depósitos com mosto ou vinho a granel ainda NÃO certificado, por local + vinho.
        Map<Long, PlaneamentoVinho> moagemPlano = new HashMap<>();
        for (ProcessoMoagem mo : moagemRepo.findAll()) {
            if (mo.getPlano() != null) moagemPlano.put(mo.getId(), mo.getPlano());
        }
        Map<String, Loteamento> lotePorCodigo = new HashMap<>();
        for (Loteamento lt : loteRepo.findAll()) {
            if (lt.getCodigo() != null) lotePorCodigo.put(lt.getCodigo(), lt);
        }
        List<Map<String, Object>> granel = new ArrayList<>();
        List<Mosto> mostosEGranel = new ArrayList<>();
        for (EstadoMosto est : EstadoMosto.values()) mostosEGranel.addAll(mostoRepo.findByEstadoOrderByDataProducaoDesc(est));
        for (Mosto m : mostosEGranel) {
            if (m.isCertificado() || m.getLitros() == null || m.getLitros().signum() <= 0) continue;
            String localRef = null;
            String local = "—";
            if (m.getTalha() != null && m.getTalha().getAdega() != null) {
                localRef = "ADEGA:" + m.getTalha().getAdega().getId(); local = "Talha " + m.getTalha().getIdentificacao();
            } else if (m.getDeposito() != null && !m.getDeposito().getLocalRef().isEmpty()) {
                localRef = m.getDeposito().getLocalRef(); local = "Depósito " + m.getDeposito().getIdentificacao();
            }
            if (localRef == null) continue;
            // O nome do vinho: o do proprio mosto (ja e' o da tabela); senao o do lote ou do planeamento.
            Loteamento lt = m.getLoteCodigo() != null ? lotePorCodigo.get(m.getLoteCodigo()) : null;
            PlaneamentoVinho w = m.getOrigemMoagemId() != null ? moagemPlano.get(m.getOrigemMoagemId()) : null;
            String nome = m.getVinhoNome() != null && !m.getVinhoNome().isBlank() ? m.getVinhoNome()
                    : (lt != null ? lt.getNome() : (w != null ? w.getNomeVinho() : null));
            if (nome == null || nome.isBlank()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.getId());
            row.put("localRef", localRef);
            row.put("fase", m.getEstado() == EstadoMosto.VINHO_GRANEL ? "GRANEL" : "MOSTO");
            row.put("vinho", nome);
            row.put("vinhoRotulo", rotulos.getOrDefault(nome, nome));
            row.put("label", m.getCodigo() + " · " + local + " · " + (m.getLitros() == null ? "0" : m.getLitros().toPlainString()) + " L");
            granel.add(row);
        }
        model.addAttribute("granelDisponivel", granel);

        // ENGARRAFADO: contentores / paletes com stock e vinho ainda NÃO certificado;
        // escolhe-se o vinho e aparecem so' os contentores desse vinho.
        // So' fica de fora o contentor que esta ele proprio certificado (a ficha do
        // vinho engarrafado certificada nao esconde contentores por certificar).
        // Os ja certificados vao a parte, so' para se ver porque nao estao disponiveis.
        Map<Long, String> nomeVeg = new HashMap<>();
        for (VinhoEngarrafado v : engarrafadoRepo.findAll()) nomeVeg.put(v.getId(), v.getNome());
        List<Map<String, Object>> contentores = new ArrayList<>();
        List<Map<String, Object>> jaCertificados = new ArrayList<>();
        for (ContentorGarrafas c : garrafasRepo.findAllByOrderByNomeAsc()) {
            if (c.getGarrafasAtuais() <= 0) continue;
            String vinho = vinhoDoContentor(c.getVinhoNome(), c.getVinhoEngarrafadoId(), nomeVeg);
            Map<String, Object> row = linhaContentor(c.getId(), TipoEmbalagem.GARRAFA, vinho, rotulos,
                    c.getCodigo() + " · " + c.getNome() + " · " + c.getLocalizacao() + " · " + c.getGarrafasAtuais() + " garrafas");
            if (c.isCertificado()) { row.put("certificacao", c.getCertificacaoCodigo()); jaCertificados.add(row); }
            else contentores.add(row);
        }
        for (ContentorBagInBox c : bibRepo.findAllByOrderByNomeAsc()) {
            if (c.getUnidadesAtuais() <= 0) continue;
            String vinho = vinhoDoContentor(c.getVinhoNome(), c.getVinhoEmbaladoId(), nomeVeg);
            Map<String, Object> row = linhaContentor(c.getId(), TipoEmbalagem.BAG_IN_BOX, vinho, rotulos,
                    c.getCodigo() + " · " + c.getNome() + " · " + c.getLocalizacao() + " · " + c.getUnidadesAtuais() + " unidades");
            if (c.isCertificado()) { row.put("certificacao", c.getCertificacaoCodigo()); jaCertificados.add(row); }
            else contentores.add(row);
        }
        model.addAttribute("contentoresJaCertificados", jaCertificados);
        model.addAttribute("contentoresDisponiveis", contentores);
        model.addAttribute("tiposEmbalagem", TipoEmbalagem.values());
    }

    /** O vinho do contentor: o nome que tem; se estiver vazio, o da ficha de vinho engarrafado. */
    private static String vinhoDoContentor(String vinhoNome, Long vegId, Map<Long, String> nomeVeg) {
        if (vinhoNome != null && !vinhoNome.isBlank()) return vinhoNome;
        return vegId != null ? nomeVeg.get(vegId) : null;
    }

    private Map<String, Object> linhaContentor(Long id, TipoEmbalagem tipo, String vinho, Map<String, String> rotulos,
                                               String label) {
        String nome = vinho != null && !vinho.isBlank() ? vinho : "Vinho sem nome";
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("tipo", tipo.name());
        row.put("vinho", nome);
        row.put("vinhoRotulo", rotulos.getOrDefault(nome, nome));
        row.put("label", label);
        return row;
    }

    private static String limitar(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("ROLE_ADMIN"));
    }

    private boolean podeAceder(ProcessoCertificacao p, Authentication auth) {
        return isAdmin(auth) || auth.getName().equals(p.getCriadoPor());
    }
}
