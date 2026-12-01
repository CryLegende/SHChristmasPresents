package org.Cry_Legende.sHChristmasPresents.flocons;

/**
 * Ce que le plafond du jour d'une source fait d'un gain, calculé avant que le gain soit compté : les Flocons de base
 * comptés au tarif plein, et ce que le joueur doit en voir. Ne touche à rien : les montants versés viennent d'ici, les
 * messages de {@link Flocons#gagner} aussi.
 *
 * @param effectif  Flocons de base retenus : la part sous le plafond au tarif plein, la part au-delà × {@code au-dela}
 * @param reduit    vrai si une part du gain est au-delà du plafond et que {@code au-dela} est sous 1 (un facteur d'au
 *                  moins 1 ne réduit rien)
 * @param premiere  vrai si c'est le premier gain du jour réduit par le plafond (celui qui franchit le plafond, ou le
 *                  premier une fois le plafond atteint pile) ; relu des compteurs du jour, donc le même après un
 *                  redémarrage
 * @param rien      vrai si la part au-delà du plafond ne rapporte rien ({@code au-dela} à 0)
 * @param pourcent  {@code au-dela} en pour cent, arrondi
 */
public record Plafond(double effectif, boolean reduit, boolean premiere, boolean rien, long pourcent) {

    /**
     * @param plafondJour Flocons de base comptés plein tarif par jour (0 = pas de plafond)
     * @param auDela      facteur de la part au-delà du plafond
     * @param montant     Flocons de base du gain
     * @param dejaCompte  Flocons de base déjà comptés aujourd'hui pour cette source
     */
    public static Plafond calculer(int plafondJour, double auDela, int montant, long dejaCompte) {
        long pourcent = Math.round(auDela * 100);
        if (plafondJour <= 0) {
            return new Plafond(montant, false, false, false, pourcent);
        }
        long dans = Math.max(0, Math.min(montant, plafondJour - dejaCompte));
        double effectif = dans + (montant - dans) * auDela;
        boolean reduit = dejaCompte + montant > plafondJour && auDela < 1;
        return new Plafond(effectif, reduit, reduit && dejaCompte <= plafondJour, auDela <= 0, pourcent);
    }

    /** Barre d'action « gains réduits » à la place de la barre normale, même quand rien n'est versé. */
    public boolean barreReduite() {
        return reduit && !rien;
    }

    /** Message de chat « plafond atteint, la suite rapporte N % », une fois par joueur, source et jour. */
    public boolean message() {
        return premiere && !rien;
    }

    /** Message de chat « plafond atteint, plus rien jusqu'à minuit », une fois par joueur, source et jour. */
    public boolean messageZero() {
        return premiere && rien;
    }
}
