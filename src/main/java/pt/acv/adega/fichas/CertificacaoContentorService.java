package pt.acv.adega.fichas;

import org.springframework.stereotype.Service;
import pt.acv.adega.movimentos.MovimentoStockService;
import pt.acv.adega.processos.certificacao.ProcessoCertificacao;
import pt.acv.adega.processos.certificacao.ProcessoCertificacaoRepository;
import pt.acv.adega.produtos.Mosto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * A certificacao acompanha o vinho: passa do vinho a granel certificado para
 * os contentores onde e' engarrafado (e entre contentores numa transferencia),
 * e sai da ficha quando o contentor fica vazio. Cada passo fica com a data no
 * historico do contentor.
 */
@Service
public class CertificacaoContentorService implements org.springframework.boot.CommandLineRunner {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ContentorGarrafasRepository garrafasRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final ProcessoCertificacaoRepository certRepo;
    private final MovimentoStockService movimentos;

    public CertificacaoContentorService(ContentorGarrafasRepository garrafasRepo, ContentorBagInBoxRepository bibRepo,
                                        ProcessoCertificacaoRepository certRepo, MovimentoStockService movimentos) {
        this.garrafasRepo = garrafasRepo;
        this.bibRepo = bibRepo;
        this.certRepo = certRepo;
        this.movimentos = movimentos;
    }

    // ----- do vinho a granel para o contentor (engarrafamento) -----

    public void transferirDoGranel(Mosto origem, ContentorGarrafas c, String processo) {
        if (origem == null || !origem.isCertificado() || c == null) return;
        aplicar(c, origem.getCertificacaoCodigo(), origem.getValidadeCertificacao());
        garrafasRepo.save(c);
        movimentos.notaContentor(c, processo, textoTransferencia(origem.getCertificacaoCodigo(),
                origem.getCodigo() + " · " + origem.getLocalizacao()));
    }

    public void transferirDoGranel(Mosto origem, ContentorBagInBox c, String processo) {
        if (origem == null || !origem.isCertificado() || c == null) return;
        aplicar(c, origem.getCertificacaoCodigo(), origem.getValidadeCertificacao());
        bibRepo.save(c);
        movimentos.notaPalete(c, processo, textoTransferencia(origem.getCertificacaoCodigo(),
                origem.getCodigo() + " · " + origem.getLocalizacao()));
    }

    // ----- de um contentor para outro (transferencia) -----

    public void copiar(ContentorGarrafas origem, ContentorGarrafas destino, String processo) {
        if (origem == null || destino == null || !origem.isCertificado()) return;
        aplicar(destino, origem.getCertificacaoCodigo(), origem.getValidadeCertificacao());
        garrafasRepo.save(destino);
        movimentos.notaContentor(destino, processo, textoTransferencia(origem.getCertificacaoCodigo(), "contentor " + origem.getNome()));
    }

    public void copiar(ContentorBagInBox origem, ContentorBagInBox destino, String processo) {
        if (origem == null || destino == null || !origem.isCertificado()) return;
        aplicar(destino, origem.getCertificacaoCodigo(), origem.getValidadeCertificacao());
        bibRepo.save(destino);
        movimentos.notaPalete(destino, processo, textoTransferencia(origem.getCertificacaoCodigo(), "palete " + origem.getNome()));
    }

    // ----- contentor vazio: a certificacao do vinho que la' estava sai da ficha -----

    public void retirarSeVazio(ContentorGarrafas c, String processo) {
        if (c == null || c.getGarrafasAtuais() > 0 || !temCertificacao(c.isCertificado(), c.getCertificacaoCodigo(), c.isTemCertificadoPdf())) return;
        String codigo = c.getCertificacaoCodigo();
        limpar(c);
        garrafasRepo.save(c);
        movimentos.notaContentor(c, processo, textoRetirada(codigo));
    }

    public void retirarSeVazio(ContentorBagInBox c, String processo) {
        if (c == null || c.getUnidadesAtuais() > 0 || !temCertificacao(c.isCertificado(), c.getCertificacaoCodigo(), c.isTemCertificadoPdf())) return;
        String codigo = c.getCertificacaoCodigo();
        limpar(c);
        bibRepo.save(c);
        movimentos.notaPalete(c, processo, textoRetirada(codigo));
    }

    /**
     * Acerto ao arrancar: contentores e paletes que ja estavam vazios antes de
     * a certificacao sair sozinha ao esvaziar. Nao repete (depois de limpo, ja
     * nao tem certificacao).
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public void run(String... args) {
        for (ContentorGarrafas c : garrafasRepo.findAll()) retirarSeVazio(c, "Acerto da certificação");
        for (ContentorBagInBox c : bibRepo.findAll()) retirarSeVazio(c, "Acerto da certificação");
    }

    // ----- auxiliares -----

    private static boolean temCertificacao(boolean certificado, String codigo, boolean pdf) {
        return certificado || codigo != null || pdf;
    }

    private String textoTransferencia(String codigo, String de) {
        return "Certificação" + (codigo != null ? " " + codigo : "") + " transferida de " + de
                + " em " + LocalDate.now().format(DATA);
    }

    private String textoRetirada(String codigo) {
        return "Certificação" + (codigo != null ? " " + codigo : "") + " retirada da ficha — contentor ficou vazio em "
                + LocalDate.now().format(DATA) + " (fica neste histórico)";
    }

    private void aplicar(ContentorGarrafas c, String codigo, LocalDate validade) {
        ProcessoCertificacao p = codigo != null ? certRepo.findFirstByCodigo(codigo).orElse(null) : null;
        c.setCertificado(true);
        c.setValidadeCertificacao(validade);
        c.setCertificacaoCodigo(codigo);
        c.setCertificacaoDesde(LocalDate.now());
        c.setCertificadoPdf(p != null ? p.getCertificadoPdf() : null);
        c.setCertificadoPdfNome(p != null ? p.getCertificadoPdfNome() : null);
        c.setCertificadoPdfTipo(p != null ? p.getCertificadoPdfTipo() : null);
    }

    private void aplicar(ContentorBagInBox c, String codigo, LocalDate validade) {
        ProcessoCertificacao p = codigo != null ? certRepo.findFirstByCodigo(codigo).orElse(null) : null;
        c.setCertificado(true);
        c.setValidadeCertificacao(validade);
        c.setCertificacaoCodigo(codigo);
        c.setCertificacaoDesde(LocalDate.now());
        c.setCertificadoPdf(p != null ? p.getCertificadoPdf() : null);
        c.setCertificadoPdfNome(p != null ? p.getCertificadoPdfNome() : null);
        c.setCertificadoPdfTipo(p != null ? p.getCertificadoPdfTipo() : null);
    }

    private void limpar(ContentorGarrafas c) {
        c.setCertificado(false);
        c.setValidadeCertificacao(null);
        c.setCertificacaoCodigo(null);
        c.setCertificacaoDesde(null);
        c.setCertificadoPdf(null);
        c.setCertificadoPdfNome(null);
        c.setCertificadoPdfTipo(null);
    }

    private void limpar(ContentorBagInBox c) {
        c.setCertificado(false);
        c.setValidadeCertificacao(null);
        c.setCertificacaoCodigo(null);
        c.setCertificacaoDesde(null);
        c.setCertificadoPdf(null);
        c.setCertificadoPdfNome(null);
        c.setCertificadoPdfTipo(null);
    }
}
