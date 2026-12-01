package org.Cry_Legende.sHChristmasPresents.flocons;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlafondTest {

    /** Le calcul de Flocons.gagner avant 2.3.1, recopié tel quel : les montants versés ne doivent pas bouger. */
    private static double effectifAvant(int plafondJour, double auDela, int montant, long dejaCompte) {
        double effectif = montant;
        if (plafondJour > 0) {
            long dans = Math.max(0, Math.min(montant, plafondJour - dejaCompte));
            effectif = dans + (montant - dans) * auDela;
        }
        return effectif;
    }

    @Test
    void montantsInchanges() {
        Random hasard = new Random(2026);
        int[] plafonds = {0, 1, 40, 80, 120, 500};
        double[] audela = {0, 0.1, 0.25, 0.5, 1, 1.5};
        for (int plafond : plafonds) {
            for (double facteur : audela) {
                for (int i = 0; i < 2000; i++) {
                    int montant = 1 + hasard.nextInt(60);
                    long deja = hasard.nextInt(700);
                    assertEquals(effectifAvant(plafond, facteur, montant, deja),
                            Plafond.calculer(plafond, facteur, montant, deja).effectif(), 0.0,
                            plafond + " " + facteur + " " + montant + " " + deja);
                }
            }
        }
    }

    @Test
    void sansPlafondRienNeEstReduit() {
        Plafond p = Plafond.calculer(0, 0.25, 25, 10_000);
        assertEquals(25, p.effectif());
        assertFalse(p.reduit());
        assertFalse(p.barreReduite());
        assertFalse(p.message());
        assertFalse(p.messageZero());
    }

    @Test
    void sousLePlafondRienNeEstReduit() {
        Plafond p = Plafond.calculer(80, 0.25, 2, 40);
        assertEquals(2, p.effectif());
        assertFalse(p.reduit());
        assertFalse(p.barreReduite());
        assertFalse(p.message());
    }

    @Test
    void plafondAtteintPileNEstPasEncoreReduit() {
        Plafond p = Plafond.calculer(80, 0.25, 2, 78);
        assertEquals(2, p.effectif());
        assertFalse(p.reduit());
        assertFalse(p.barreReduite());
    }

    @Test
    void gainQuiFranchitLePlafondEstReduitEtAnnonce() {
        // 79 de base comptés, +2 : 1 au tarif plein, 1 au quart
        Plafond p = Plafond.calculer(80, 0.25, 2, 79);
        assertEquals(1.25, p.effectif(), 1e-12);
        assertTrue(p.reduit());
        assertTrue(p.barreReduite());
        assertTrue(p.message());
        assertFalse(p.messageZero());
        assertEquals(25, p.pourcent());
    }

    @Test
    void premierGainApresLePlafondPileEstAnnonce() {
        Plafond p = Plafond.calculer(80, 0.25, 2, 80);
        assertEquals(0.5, p.effectif(), 1e-12);
        assertTrue(p.barreReduite());
        assertTrue(p.message());
    }

    @Test
    void gainsSuivantsReduitsSansNouveauMessage() {
        Plafond p = Plafond.calculer(80, 0.25, 2, 82);
        assertEquals(0.5, p.effectif(), 1e-12);
        assertTrue(p.reduit());
        assertTrue(p.barreReduite());
        assertFalse(p.message());
        assertFalse(p.messageZero());
    }

    @Test
    void barreReduiteMemeQuandRienNEstVerse() {
        // 0,5 Flocon de base : rien n'est versé (la fraction est reportée), la barre doit quand même le dire
        Plafond p = Plafond.calculer(80, 0.25, 2, 200);
        int verse = (int) Math.floor(p.effectif() + 1e-9);
        assertEquals(0, verse);
        assertTrue(p.barreReduite());
    }

    @Test
    void auDelaZeroGardeLeComportementEtNAjouteQueLeMessageZero() {
        Plafond avant = Plafond.calculer(40, 0, 5, 38);
        assertEquals(2, avant.effectif(), 1e-12);
        assertTrue(avant.reduit());
        assertTrue(avant.rien());
        assertFalse(avant.barreReduite(), "la barre normale reste");
        assertFalse(avant.message());
        assertTrue(avant.messageZero());

        Plafond apres = Plafond.calculer(40, 0, 5, 45);
        assertEquals(0, apres.effectif(), 0.0);
        assertFalse(apres.barreReduite());
        assertFalse(apres.messageZero(), "une seule fois");
    }

    @Test
    void facteurDAuMoinsUnNeReduitRien() {
        for (double facteur : new double[]{1, 1.5}) {
            Plafond p = Plafond.calculer(80, facteur, 10, 200);
            assertFalse(p.reduit());
            assertFalse(p.barreReduite());
            assertFalse(p.message());
        }
    }

    @Test
    void pourcentArrondi() {
        assertEquals(25, Plafond.calculer(80, 0.25, 1, 100).pourcent());
        assertEquals(50, Plafond.calculer(80, 0.5, 1, 100).pourcent());
        assertEquals(33, Plafond.calculer(80, 0.333, 1, 100).pourcent());
        assertEquals(10, Plafond.calculer(80, 0.1, 1, 100).pourcent());
    }

    /** Sur une journée de gains de tailles variées : un seul message, sur le premier gain réduit, toujours. */
    @Test
    void unSeulMessageParJourEtParSource() {
        Random hasard = new Random(7);
        int[] gains = {1, 2, 4, 25};
        for (double facteur : new double[]{0, 0.25}) {
            for (int jour = 0; jour < 500; jour++) {
                long deja = 0;
                int messages = 0;
                boolean dejaReduit = false;
                for (int n = 0; n < 120; n++) {
                    int montant = gains[hasard.nextInt(gains.length)];
                    Plafond p = Plafond.calculer(80, facteur, montant, deja);
                    if (p.message() || p.messageZero()) {
                        messages++;
                        assertFalse(dejaReduit, "le message vient au premier gain réduit");
                    }
                    if (p.reduit()) {
                        dejaReduit = true;
                    } else {
                        assertFalse(dejaReduit, "un gain n'est plus à plein tarif une fois le plafond franchi");
                    }
                    deja += montant;
                }
                assertEquals(1, messages, "jour " + jour + " facteur " + facteur);
            }
        }
    }

    @Test
    void versesEnCoursCompteSeulementLesJoueursOuverts() {
        VersesEnCours v = new VersesEnCours();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        v.ajouter(a, 5);
        assertEquals(0, v.ouverts(), "un joueur sans cadeau en cours n'est pas noté");
        v.debut(a);
        v.ajouter(a, 6);
        v.ajouter(b, 99);
        assertEquals(1, v.ouverts());
        assertEquals(6, v.fin(a));
        assertEquals(0, v.fin(a), "compte effacé");
        assertEquals(0, v.ouverts());
        v.debut(a);
        assertEquals(0, v.fin(a), "rien versé : 0, pas la valeur de l'ouverture d'avant");
    }
}
