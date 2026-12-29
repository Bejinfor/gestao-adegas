package pt.acv.adega.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Listagens → Certificações: controlo de litros, garrafas, contentores e rótulos/etiquetas. */
@Controller
@RequestMapping("/listagens/certificacoes")
public class CertificacoesListagemController {

    private final CertificacoesListagemService service;

    public CertificacoesListagemController(CertificacoesListagemService service) {
        this.service = service;
    }

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("linhas", service.listar());
        return "listagens/certificacoes";
    }
}
