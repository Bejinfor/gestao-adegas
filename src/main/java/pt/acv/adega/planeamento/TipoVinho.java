package pt.acv.adega.planeamento;

/**
 * Tipo de vinho: usado no planeamento e na tabela de vinhos (Fichas → Vinhos).
 * Os quatro do cliente mais o Espumante, que fica por causa dos planeamentos
 * antigos que o usam. Guardado como texto (nao enum nativo do MySQL), para se
 * poderem juntar tipos sem mexer na coluna.
 */
public enum TipoVinho {
    BRANCO("Branco"),
    TINTO("Tinto"),
    PALHETE("Palhete"),
    ROSADO("Rosado"),
    ESPUMANTE("Espumante");

    private final String descricao;

    TipoVinho(String descricao) { this.descricao = descricao; }

    public String getDescricao() { return descricao; }
}
