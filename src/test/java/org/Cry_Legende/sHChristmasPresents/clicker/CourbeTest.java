package org.Cry_Legende.sHChristmasPresents.clicker;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Courbe des niveaux (coût plafonné), notes de la gamme et tirage de la boule dorée. */
class CourbeTest {

    /** Réglages de prod : 70 × 1,22^(N-1), chaque niveau coûtant au plus 24 000. */
    private static int cumul(int n) {
        return (int) Math.max(1, 70 * Math.pow(1.22, n - 1));
    }

    @Test
    void basculeAuPremierNiveauQuiCouteLePlafond() {
        int b = Clicker.bascule(70, 1.22, 24000);
        assertTrue(cumul(b) - cumul(b - 1) >= 24000, "le niveau de bascule coûte au moins le plafond");
        assertTrue(cumul(b - 1) - cumul(b - 2) < 24000, "le niveau d'avant coûte moins");
        assertEquals(39, b);
    }

    @Test
    void sansPlafondPasDeBascule() {
        assertEquals(Integer.MAX_VALUE, Clicker.bascule(70, 1.22, 0));
    }

    @Test
    void aucunNiveauNeCouteJamaisPlusQuAujourdhui() {
        int b = Clicker.bascule(70, 1.22, 24000);
        long precedent = 0;
        for (int n = 1; n < 300; n++) {
            long requis = n < b ? cumul(n) : (long) cumul(b - 1) + (long) (n - b + 1) * 24000;
            assertTrue(requis <= Math.max(cumul(n), requis) && requis >= precedent, "niveau " + n);
            if (n < b) {
                assertEquals(cumul(n), requis, "niveau " + n + " inchangé avant la bascule");
            } else {
                assertTrue(requis <= cumul(n), "niveau " + n + " jamais plus cher qu'avant");
                assertEquals(24000, requis - precedent, "niveau " + n + " coûte le plafond");
            }
            precedent = requis;
        }
    }

    @Test
    void gammeBorneeEntreUnDemiEtDeux() {
        assertEquals(0.8f, Clicker.hauteur(0.8f, 0), 1e-6);
        assertEquals(1.6f, Clicker.hauteur(0.8f, 12), 1e-4);
        assertEquals(2.0f, Clicker.hauteur(0.8f, 24), 1e-6);
        assertEquals(0.5f, Clicker.hauteur(0.2f, 0), 1e-6);
    }

    @Test
    void tirageSuitLesPoids() {
        List<Clicker.Gain> gains = List.of(new Clicker.Gain(62, 100, 0, ""), new Clicker.Gain(27, 0, 1, ""),
                new Clicker.Gain(8, 0, 2, ""), new Clicker.Gain(2.7, 0, 5, "super"), new Clicker.Gain(0.3, 0, 25, "jackpot"));
        int n = 200_000;
        double boules = 0;
        double clics = 0;
        int jackpots = 0;
        for (int i = 0; i < n; i++) {
            Clicker.Gain g = Clicker.tirer(gains);
            boules += g.boules();
            clics += g.clics();
            if (g.titre().equals("jackpot")) {
                jackpots++;
            }
        }
        assertEquals(0.64, boules / n, 0.03, "0,64 boule par boule dorée en moyenne");
        assertEquals(62, clics / n, 1.5, "62 clics par boule dorée en moyenne");
        assertEquals(0.003, jackpots / (double) n, 0.001, "un jackpot sur 333");
    }
}
