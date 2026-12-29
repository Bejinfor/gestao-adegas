package pt.acv.adega.processos.certificacao;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.processos.EstadoProcesso;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;
import pt.acv.adega.produtos.VinhoEngarrafado;
import pt.acv.adega.produtos.VinhoEngarrafadoRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Fecho/reabertura da certificacao. Ao fechar com resultado APROVADO, marca o
 * produto (a granel ou engarrafado) como certificado, com a validade indicada.
 */
@Service
public class CertificacaoService implements org.springframework.boot.CommandLineRunner {

    private final ProcessoCertificacaoRepository repo;
    private final MostoRepository mostoRepo;
    private final VinhoEngarrafadoRepository engarrafadoRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final pt.acv.adega.movimentos.MovimentoStockService movimentos;

    public CertificacaoService(ProcessoCertificacaoRepository repo, MostoRepository mostoRepo,
                               ContentorGarrafasRepository contentorRepo, ContentorBagInBoxRepository bibRepo,
                               VinhoEngarrafadoRepository engarrafadoRepo,
                               pt.acv.adega.movimentos.MovimentoStockService movimentos) {
        this.repo = repo;
        this.mostoRepo = mostoRepo;
        this.engarrafadoRepo = engarrafadoRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
        this.movimentos = movimentos;
    }

    /**
     * Mosto / vinho a granel: marca a ficha e deixa registado no historico da
     * talha ou deposito onde esta.
     */
    private void marcarMosto(Mosto m, ProcessoCertificacao p, boolean aprovado) {
        m.setCertificado(aprovado);
        m.setValidadeCertificacao(aprovado ? p.getValidade() : null);
        m.setCertificacaoCodigo(aprovado ? p.getCodigo() : null);
        mostoRepo.save(m);
        String resultado = p.getResultado() != null ? p.getResultado().getDescricao().toLowerCase() : "registada";
        String texto = aprovado
                ? "Certificação aprovada" + (p.getValidade() != null ? " — válida até "
                    + p.getValidade().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "")
                : "Certificação " + resultado + " — não certificado";
        movimentos.nota(m.getTalha(), m.getDeposito(), "Certificação " + p.getCodigo(),
                texto + " (" + m.getCodigo() + ")", m.getVinhoNome());
    }

    /**
     * Certificacoes de mosto/granel fechadas antes de as talhas mostrarem a
     * certificacao: grava o codigo no mosto e deixa a nota no historico da
     * talha/deposito, com a data do fecho. Corre ao arrancar e nao repete.
     */
    @Override
    @Transactional
    public void run(String... args) {
        for (ProcessoCertificacao p : repo.findAll()) {
            if (p.getEstado() != EstadoProcesso.FECHADO || p.getResultado() != ResultadoCertificacao.APROVADO
                    || p.getAlvo() == null || !p.getAlvo().isRecipiente()) continue;
            for (Long id : idsParaCertificar(p)) {
                Mosto m = mostoRepo.findById(id).orElse(null);
                if (m == null || !m.isCertificado() || m.getCertificacaoCodigo() != null) continue;
                m.setCertificacaoCodigo(p.getCodigo());
                mostoRepo.save(m);
                movimentos.notaEm(m.getTalha(), m.getDeposito(), "Certificação " + p.getCodigo(),
                        "Certificação aprovada" + (p.getValidade() != null ? " — válida até "
                                + p.getValidade().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "")
                                + " (" + m.getCodigo() + ")", m.getVinhoNome(), p.getDataFecho());
            }
        }
    }

    private void anularMosto(Mosto m, ProcessoCertificacao p) {
        boolean eraDeste = p.getCodigo().equals(m.getCertificacaoCodigo()) || m.getCertificacaoCodigo() == null;
        if (!eraDeste) return;  // entretanto certificado por outro processo
        boolean estava = m.isCertificado();
        m.setCertificado(false);
        m.setValidadeCertificacao(null);
        m.setCertificacaoCodigo(null);
        mostoRepo.save(m);
        if (estava) {
            movimentos.nota(m.getTalha(), m.getDeposito(), "Certificação " + p.getCodigo(),
                    "Certificação anulada (processo reaberto) (" + m.getCodigo() + ")", m.getVinhoNome());
        }
    }

    @Transactional
    public void fechar(Long id) {
        ProcessoCertificacao p = repo.findById(id)
                .orElseThrow(() -> new CertificacaoException("Certificação não encontrada."));
        if (p.getEstado() == EstadoProcesso.FECHADO) throw new CertificacaoException("A certificação já está fechada.");

        // Vinho engarrafado (novo): certificam-se exatamente os contentores marcados.
        List<Long> contentores = idsContentores(p);
        if (!p.getAlvo().isRecipiente() && !contentores.isEmpty()) {
            boolean ok = p.getResultado() == ResultadoCertificacao.APROVADO;
            for (Long cid : contentores) marcarContentor(p, cid, ok, true);
            acertarVinhosEngarrafados(p, contentores, ok);
            p.setEstado(EstadoProcesso.FECHADO);
            if (p.getDataHoraFim() == null) p.setDataHoraFim(LocalDateTime.now());
            p.setDataFecho(LocalDateTime.now());
            repo.save(p);
            return;
        }

        List<Long> ids = idsParaCertificar(p);
        // Contentor cheio a mao na ficha: nao ha ficha de vinho engarrafado, por
        // isso certifica-se o proprio contentor.
        boolean soContentor = ids.isEmpty() && !p.getAlvo().isRecipiente()
                && p.getContentorId() != null;
        if (ids.isEmpty() && !soContentor) throw new CertificacaoException("Indique pelo menos um "
                + (p.getAlvo().isRecipiente() ? "talha / depósito a certificar." : "lote engarrafado a certificar."));

        boolean aprovado = p.getResultado() == ResultadoCertificacao.APROVADO;
        for (Long itemId : ids) {
            if (p.getAlvo().isRecipiente()) {
                Mosto m = mostoRepo.findById(itemId).orElse(null);
                if (m != null) marcarMosto(m, p, aprovado);
            } else {
                VinhoEngarrafado v = engarrafadoRepo.findById(itemId).orElse(null);
                if (v != null) {
                    v.setCertificado(aprovado);
                    v.setValidadeCertificacao(aprovado ? p.getValidade() : null);
                    engarrafadoRepo.save(v);
                    // Leva a certificacao aos contentores onde esse vinho esta,
                    // para se ver na ficha sem ter de ir ao processo.
                    marcarContentores(itemId, aprovado, p);
                }
            }
        }

        if (soContentor) marcarSoOContentor(p, aprovado);

        p.setEstado(EstadoProcesso.FECHADO);
        if (p.getDataHoraFim() == null) p.setDataHoraFim(LocalDateTime.now());
        p.setDataFecho(LocalDateTime.now());
        repo.save(p);
    }

    @Transactional
    public void reabrir(Long id) {
        ProcessoCertificacao p = repo.findById(id)
                .orElseThrow(() -> new CertificacaoException("Certificação não encontrada."));
        if (p.getEstado() == EstadoProcesso.ABERTO) return;
        List<Long> contentores = idsContentores(p);
        if (!p.getAlvo().isRecipiente() && !contentores.isEmpty()) {
            for (Long cid : contentores) marcarContentor(p, cid, false, false);
            acertarVinhosEngarrafados(p, contentores, false);
            p.setEstado(EstadoProcesso.ABERTO);
            p.setDataFecho(null);
            repo.save(p);
            return;
        }
        List<Long> paraLimpar = idsParaCertificar(p);
        if (paraLimpar.isEmpty() && !p.getAlvo().isRecipiente() && p.getContentorId() != null) {
            marcarSoOContentor(p, false);
        }
        for (Long itemId : paraLimpar) {
            if (p.getAlvo().isRecipiente()) {
                Mosto m = mostoRepo.findById(itemId).orElse(null);
                if (m != null) anularMosto(m, p);
            } else {
                VinhoEngarrafado v = engarrafadoRepo.findById(itemId).orElse(null);
                if (v != null) {
                    v.setCertificado(false);
                    v.setValidadeCertificacao(null);
                    engarrafadoRepo.save(v);
                    marcarContentores(itemId, false, null);
                }
            }
        }
        p.setEstado(EstadoProcesso.ABERTO);
        p.setDataFecho(null);
        repo.save(p);
    }

    /**
     * Poe (ou tira) a certificacao nos contentores de garrafas e nas paletes de
     * bag-in-box que tenham este vinho. So' toca nos que foram certificados por
     * um processo — os que foram preenchidos a mao na ficha ficam como estao.
     */
    private void marcarContentores(Long vinhoEngarrafadoId, boolean aprovado, ProcessoCertificacao p) {
        for (ContentorGarrafas c : contentorRepo.findByVinhoEngarrafadoId(vinhoEngarrafadoId)) {
            if (!aprovado && !ehDoProcesso(c.getCertificacaoCodigo(), p)) continue;
            aplicar(aprovado, p,
                    c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                    c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
            contentorRepo.save(c);
        }
        for (ContentorBagInBox c : bibRepo.findByVinhoEmbaladoIdOrderByNomeAsc(vinhoEngarrafadoId)) {
            if (!aprovado && !ehDoProcesso(c.getCertificacaoCodigo(), p)) continue;
            aplicar(aprovado, p,
                    c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                    c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
            bibRepo.save(c);
        }
    }

    private boolean ehDoProcesso(String codigoNoContentor, ProcessoCertificacao p) {
        // A reabrir (p == null) so' limpa o que veio de algum processo.
        return codigoNoContentor != null && !codigoNoContentor.isBlank();
    }

    private void aplicar(boolean aprovado, ProcessoCertificacao p,
                         java.util.function.Consumer<Boolean> setCertificado,
                         java.util.function.Consumer<java.time.LocalDate> setValidade,
                         java.util.function.Consumer<String> setCodigo,
                         java.util.function.Consumer<byte[]> setPdf,
                         java.util.function.Consumer<String> setPdfNome,
                         java.util.function.Consumer<String> setPdfTipo) {
        setCertificado.accept(aprovado);
        setValidade.accept(aprovado && p != null ? p.getValidade() : null);
        setCodigo.accept(aprovado && p != null ? p.getCodigo() : null);
        setPdf.accept(aprovado && p != null ? p.getCertificadoPdf() : null);
        setPdfNome.accept(aprovado && p != null ? p.getCertificadoPdfNome() : null);
        setPdfTipo.accept(aprovado && p != null ? p.getCertificadoPdfTipo() : null);
    }

    /**
     * Certifica (ou limpa) so' o contentor indicado no processo. E' o caso das
     * garrafas que foram registadas a mao na ficha do contentor: existem, mas
     * nao tem ficha de vinho engarrafado por tras.
     */
    private void marcarSoOContentor(ProcessoCertificacao p, boolean aprovado) {
        Long id = p.getContentorId();
        if (id == null) return;
        if (p.getTipoEmbalagem() == pt.acv.adega.fichas.TipoEmbalagem.BAG_IN_BOX) {
            bibRepo.findById(id).ifPresent(c -> {
                aplicar(aprovado, aprovado ? p : null,
                        c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                        c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
                c.setCertificacaoDesde(aprovado ? java.time.LocalDate.now() : null);
                bibRepo.save(c);
            });
        } else {
            contentorRepo.findById(id).ifPresent(c -> {
                aplicar(aprovado, aprovado ? p : null,
                        c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                        c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
                c.setCertificacaoDesde(aprovado ? java.time.LocalDate.now() : null);
                contentorRepo.save(c);
            });
        }
    }

    /** Contentores marcados no processo (vinho engarrafado, versao com varios contentores). */
    private List<Long> idsContentores(ProcessoCertificacao p) {
        List<Long> ids = new ArrayList<>();
        if (p.getContentoresIdsCsv() == null || p.getContentoresIdsCsv().isBlank()) return ids;
        for (String s : p.getContentoresIdsCsv().split(",")) {
            try { ids.add(Long.valueOf(s.trim())); } catch (Exception ignored) { }
        }
        return ids;
    }

    /**
     * Certifica (ou limpa) um contentor marcado. Ao limpar (reabrir), so' mexe
     * nos que foram certificados por este processo.
     */
    private void marcarContentor(ProcessoCertificacao p, Long id, boolean aprovado, boolean fechar) {
        if (p.getTipoEmbalagem() == pt.acv.adega.fichas.TipoEmbalagem.BAG_IN_BOX) {
            bibRepo.findById(id).ifPresent(c -> {
                if (!fechar && !p.getCodigo().equals(c.getCertificacaoCodigo())) return;
                aplicar(aprovado, aprovado ? p : null,
                        c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                        c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
                c.setCertificacaoDesde(aprovado ? java.time.LocalDate.now() : null);
                bibRepo.save(c);
            });
        } else {
            contentorRepo.findById(id).ifPresent(c -> {
                if (!fechar && !p.getCodigo().equals(c.getCertificacaoCodigo())) return;
                aplicar(aprovado, aprovado ? p : null,
                        c::setCertificado, c::setValidadeCertificacao, c::setCertificacaoCodigo,
                        c::setCertificadoPdf, c::setCertificadoPdfNome, c::setCertificadoPdfTipo);
                c.setCertificacaoDesde(aprovado ? java.time.LocalDate.now() : null);
                contentorRepo.save(c);
            });
        }
    }

    /**
     * A ficha do vinho engarrafado so' fica certificada quando todos os seus
     * contentores com stock estao certificados; assim os que ficaram de fora
     * continuam a aparecer para uma proxima certificacao.
     */
    private void acertarVinhosEngarrafados(ProcessoCertificacao p, List<Long> contentores, boolean aprovado) {
        Set<Long> vinhos = new LinkedHashSet<>();
        boolean bib = p.getTipoEmbalagem() == pt.acv.adega.fichas.TipoEmbalagem.BAG_IN_BOX;
        for (Long cid : contentores) {
            Long veg = bib ? bibRepo.findById(cid).map(ContentorBagInBox::getVinhoEmbaladoId).orElse(null)
                    : contentorRepo.findById(cid).map(ContentorGarrafas::getVinhoEngarrafadoId).orElse(null);
            if (veg != null) vinhos.add(veg);
        }
        for (Long veg : vinhos) {
            boolean todos = contentorRepo.findByVinhoEngarrafadoId(veg).stream()
                    .filter(c -> c.getGarrafasAtuais() > 0).allMatch(ContentorGarrafas::isCertificado)
                    && bibRepo.findByVinhoEmbaladoIdOrderByNomeAsc(veg).stream()
                    .filter(c -> c.getUnidadesAtuais() > 0).allMatch(ContentorBagInBox::isCertificado);
            engarrafadoRepo.findById(veg).ifPresent(v -> {
                v.setCertificado(aprovado && todos);
                v.setValidadeCertificacao(aprovado && todos ? p.getValidade() : null);
                engarrafadoRepo.save(v);
            });
        }
    }

    /** Ids dos itens a certificar: do CSV, ou (retro) do único alvo antigo. */
    private List<Long> idsParaCertificar(ProcessoCertificacao p) {
        List<Long> ids = new ArrayList<>();
        if (p.getItensIdsCsv() != null && !p.getItensIdsCsv().isBlank()) {
            for (String s : p.getItensIdsCsv().split(",")) {
                try { ids.add(Long.valueOf(s.trim())); } catch (Exception ignored) { }
            }
        } else if (p.getAlvo().isRecipiente() && p.getVinhoGranel() != null) {
            ids.add(p.getVinhoGranel().getId());
        } else if (p.getEngarrafado() != null) {
            ids.add(p.getEngarrafado().getId());
        }
        return ids;
    }
}
