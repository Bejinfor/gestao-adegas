package pt.acv.adega.tratamentos;

/**
 * Categoria do vinho a intervencionar (tratamento enológico / análise): pode
 * estar em fase de mosto (fermentação), já como vinho pronto a granel ou,
 * nas análises, já engarrafado.
 */
public enum CategoriaVinho {
    MOSTO("Mosto (em fermentação)"),
    GRANEL("Vinho a granel"),
    /** Só nas análises: vinho já nos contentores de garrafas / paletes bag-in-box. */
    GARRAFA("Vinho engarrafado");

    private final String descricao;
    CategoriaVinho(String descricao) { this.descricao = descricao; }
    public String getDescricao() { return descricao; }
}
