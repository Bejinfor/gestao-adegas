package pt.acv.adega.fichas;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;

@Controller
@RequestMapping("/fichas/contentores")
public class ContentorGarrafasController {

    private final ContentorGarrafasRepository repo;
    private final ArmazemRepository armazemRepo;
    private final AdegaRepository adegaRepo;
    private final CodigoService codigoService;
    private final pt.acv.adega.produtos.FichaVinhoContentorService fichaVinho;
    private final pt.acv.adega.movimentos.EtiquetaService etiquetas;
    private final FiltroVinhoService filtroVinho;
    private final FormatoGarrafaRepository formatoRepo;
    private final pt.acv.adega.fichas.CertificacaoContentorService certContentor;

    public ContentorGarrafasController(ContentorGarrafasRepository repo, ArmazemRepository armazemRepo,
                                       AdegaRepository adegaRepo, CodigoService codigoService,
                                       pt.acv.adega.produtos.FichaVinhoContentorService fichaVinho,
                                       pt.acv.adega.movimentos.EtiquetaService etiquetas,
                                       FiltroVinhoService filtroVinho, FormatoGarrafaRepository formatoRepo,
            pt.acv.adega.fichas.CertificacaoContentorService certContentor) {
        this.repo = repo;
        this.armazemRepo = armazemRepo;
        this.adegaRepo = adegaRepo;
        this.codigoService = codigoService;
        this.fichaVinho = fichaVinho;
        this.etiquetas = etiquetas;
        this.filtroVinho = filtroVinho;
        this.formatoRepo = formatoRepo;
        this.certContentor = certContentor;
    }

    /** Etiqueta 9 x 7 cm do contentor, com o historico do ano civil. */
    @GetMapping("/{id}/etiqueta")
    public String etiqueta(@PathVariable Long id, Model model, RedirectAttributes ra) {
        ContentorGarrafas c = repo.findById(id).orElse(null);
        if (c == null) { ra.addFlashAttribute("erro", "Contentor nao encontrado."); return "redirect:/fichas/contentores"; }
        java.util.List<String[]> linhas = new java.util.ArrayList<>();
        linhas.add(new String[]{"Local", c.getLocalizacao()});
        linhas.add(new String[]{"Formato", c.getFormatoNome()});
        linhas.add(new String[]{"Capacidade", c.getCapacidadeGarrafas() + " garrafas"});
        linhas.add(new String[]{"Garrafas atuais", c.getGarrafasAtuais() + " garrafas"});
        linhas.add(new String[]{"Vinho", c.getVinhoNome() != null && !c.getVinhoNome().isBlank() ? c.getVinhoNome() : "—"});
        linhas.add(new String[]{"Estado", (c.isRotulado() ? "Rotulado" : "Por rotular")
                + (c.isCertificado() ? " · Certificado" : "")});
        model.addAttribute("tipo", "Contentor");
        model.addAttribute("codigo", c.getCodigo());
        model.addAttribute("identificacao", c.getNome());
        model.addAttribute("linhas", linhas);
        model.addAttribute("conteudo", null);
        model.addAttribute("apto", false);
        etiquetas.preencher(model, pt.acv.adega.movimentos.TipoAlvo.CONTENTOR_GARRAFAS, id, etiquetas.anoCivil());
        return "fichas/etiqueta";
    }


    /** Descarrega o PDF do certificado guardado nesta ficha. */
    @GetMapping("/{id}/certificado")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.ByteArrayResource> certificado(
            @PathVariable Long id) {
        ContentorGarrafas c = repo.findById(id).orElse(null);
        if (c == null || !c.isTemCertificadoPdf()) {
            return org.springframework.http.ResponseEntity.notFound().build();
        }
        String nome = c.getCertificadoPdfNome() != null ? c.getCertificadoPdfNome()
                : ("certificado-" + c.getCodigo() + ".pdf");
        org.springframework.http.MediaType tipo = c.getCertificadoPdfTipo() != null
                ? org.springframework.http.MediaType.parseMediaType(c.getCertificadoPdfTipo())
                : org.springframework.http.MediaType.APPLICATION_PDF;
        return org.springframework.http.ResponseEntity.ok().contentType(tipo)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.inline().filename(nome).build().toString())
                .body(new org.springframework.core.io.ByteArrayResource(c.getCertificadoPdf()));
    }

    @GetMapping
    public String listar(@RequestParam(required = false) pt.acv.adega.planeamento.TipoVinho tipoVinho,
                         @RequestParam(required = false) Integer anoVinho,
                         @RequestParam(required = false) String vinho,
                         @RequestParam(required = false) Long contentor,
                         @RequestParam(required = false) String estado,
                         Model model) {
        var todos = repo.findAllByOrderByNomeAsc();
        FiltroVinhoService.Filtro filtro = filtroVinho.preparar(tipoVinho, anoVinho, vinho, model);
        var lista = todos.stream()
                .filter(c -> contentor == null || c.getId().equals(contentor))
                .filter(c -> !"VAZIOS".equals(estado) || c.getGarrafasAtuais() <= 0)
                .filter(c -> !"CHEIOS".equals(estado) || c.getGarrafasAtuais() > 0)
                .filter(c -> filtro.aceita(c.getVinhoNome())).toList();
        model.addAttribute("listaContentores", todos);
        model.addAttribute("fContentor", contentor);
        model.addAttribute("fEstado", estado);
        model.addAttribute("contentores", lista);
        model.addAttribute("totalGeral", todos.size());
        model.addAttribute("totalFiltrado", lista.size());
        return "fichas/contentores/lista";
    }

    @GetMapping("/novo")
    public String novo(Model model) {
        model.addAttribute("contentor", new ContentorGarrafas());
        preencherOpcoes(model);
        return "fichas/contentores/form";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes ra) {
        ContentorGarrafas c = repo.findById(id).orElse(null);
        if (c == null) { ra.addFlashAttribute("erro", "Contentor nao encontrado."); return "redirect:/fichas/contentores"; }
        model.addAttribute("contentor", c);
        preencherOpcoes(model);
        return "fichas/contentores/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("contentor") ContentorGarrafas c, BindingResult result,
                          @RequestParam(value = "certificadoFicheiro", required = false) org.springframework.web.multipart.MultipartFile certificadoFicheiro,
                          @RequestParam(value = "vinhosRotulagemSel", required = false) java.util.List<String> vinhosRotulagemSel,
                          Model model, RedirectAttributes ra) {
        if (result.hasErrors()) {
            preencherOpcoes(model);
            return "fichas/contentores/form";
        }
        if (c.getId() == null) {
            c.setCodigo(codigoService.proximoCodigo(ContentorGarrafas.PREFIXO));
        }
        // Sem capacidade indicada, assume o máximo fixo do formato.
        if (c.getCapacidadeGarrafas() <= 0 && c.getFormato() != null) {
            c.setCapacidadeGarrafas(c.getFormato().getMaximoGarrafas());
        }
        // Ao editar, o formato antigo (fixo) nao vem do formulario: mantem-se.
        if (c.getId() != null) {
            repo.findById(c.getId()).ifPresent(antigo -> { if (c.getTipoGarrafa() == null) c.setTipoGarrafa(antigo.getTipoGarrafa()); });
        }
        // Mantem o PDF ja guardado se nao vier ficheiro novo.
        if (c.getId() != null) {
            repo.findById(c.getId()).ifPresent(antigo -> {
                if (c.getCertificadoPdf() == null) {
                    c.setCertificadoPdf(antigo.getCertificadoPdf());
                    c.setCertificadoPdfNome(antigo.getCertificadoPdfNome());
                    c.setCertificadoPdfTipo(antigo.getCertificadoPdfTipo());
                }
                if (c.getCertificacaoCodigo() == null) c.setCertificacaoCodigo(antigo.getCertificacaoCodigo());
                // Continua certificado mas a validade nao veio: mantem a que estava.
                if (c.isCertificado() && c.getValidadeCertificacao() == null) c.setValidadeCertificacao(antigo.getValidadeCertificacao());
                // O formulario nao traz a ligacao ao vinho engarrafado: sem isto perdia-se ao editar.
                if (c.getVinhoEngarrafadoId() == null && c.getGarrafasAtuais() > 0) {
                    c.setVinhoEngarrafadoId(antigo.getVinhoEngarrafadoId());
                }
            });
        }
        if (certificadoFicheiro != null && !certificadoFicheiro.isEmpty()) {
            try {
                c.setCertificadoPdf(certificadoFicheiro.getBytes());
                c.setCertificadoPdfNome(certificadoFicheiro.getOriginalFilename());
                c.setCertificadoPdfTipo(certificadoFicheiro.getContentType());
            } catch (java.io.IOException e) {
                ra.addFlashAttribute("erro", "Nao foi possivel ler o PDF do certificado.");
                return "redirect:/fichas/contentores";
            }
        }
        // Sem certificacao, nao fica validade nem PDF pendurados.
        if (!c.isCertificado()) {
            c.setValidadeCertificacao(null);
            c.setCertificacaoCodigo(null);
        }
        c.definirVinhosRotulagem(vinhosRotulagemSel);
        repo.save(c);
        certContentor.retirarSeVazio(c, "Ficha do contentor");
        String ficha = fichaVinho.garantir(c);
        ra.addFlashAttribute("sucesso", "Contentor guardado: " + c.getCodigo()
                + (ficha != null ? " · vinho engarrafado registado: " + ficha : ""));
        return "redirect:/fichas/contentores";
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, RedirectAttributes ra) {
        repo.deleteById(id);
        ra.addFlashAttribute("sucesso", "Contentor eliminado.");
        return "redirect:/fichas/contentores";
    }

    private void preencherOpcoes(Model model) {
        model.addAttribute("formatos", formatoRepo.findAllByOrderByNomeAsc());
        model.addAttribute("armazens", armazemRepo.findAllByOrderByNomeAsc());
        model.addAttribute("adegas", adegaRepo.findAllByOrderByNomeAsc());
    }
}
