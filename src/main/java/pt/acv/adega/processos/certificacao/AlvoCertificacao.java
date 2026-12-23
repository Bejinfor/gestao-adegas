package pt.acv.adega.processos.certificacao;

/**
 * Fase do produto a certificar. Mosto e vinho a granel estao em talhas e
 * depositos (mesmas fichas de mosto, so' muda o estado); o engarrafado esta
 * nos contentores / paletes.
 */
public enum AlvoCertificacao {
    MOSTO("Mosto (em fermentação)"),
    GRANEL("Vinho a granel"),
    ENGARRAFADO("Vinho engarrafado");

    private final String descricao;
    AlvoCertificacao(String descricao) { this.descricao = descricao; }
    public String getDescricao() { return descricao; }

    /** Certifica-se em talhas/depositos (mosto ou granel), e nao em contentores. */
    public boolean isRecipiente() { return this != ENGARRAFADO; }
}
