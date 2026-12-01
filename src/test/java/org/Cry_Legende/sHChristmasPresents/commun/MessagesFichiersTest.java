package org.Cry_Legende.sHChristmasPresents.commun;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.sHChristmasPresents.FusionYaml;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesFichiersTest {

    private static String ressource(String nom) throws IOException {
        try (InputStream in = MessagesFichiersTest.class.getResourceAsStream(nom)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static YamlConfiguration yaml(String texte) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(texte);
        return y;
    }

    private static String clair(String texte) {
        return PlainTextComponentSerializer.plainText().serialize(Messages.legacy(texte));
    }

    @Test
    void textesParDefautDuJar() throws Exception {
        YamlConfiguration jar = yaml(ressource("/messages.yml"));
        assertEquals("&b+{montant} Flocons ❄ &8(&7plafond du jour atteint, {pourcent} % du gain jusqu'à minuit&8)",
                jar.getString("flocons.gains-reduits"));
        assertEquals("&7&l« &e&lSH &8&l» &7Plafond du jour atteint pour les &f{source}&7, la suite rapporte &f{pourcent} % &7jusqu'à minuit &8(/flocons)",
                jar.getString("flocons.plafond-atteint"));
        assertEquals("&7&l« &e&lSH &8&l» &7Plafond du jour atteint pour les &f{source}&7, plus rien jusqu'à minuit &8(/flocons)",
                jar.getString("flocons.plafond-atteint-zero"));
        assertEquals("&e+{montant} ❄", jar.getString("village.sous-titres.dore"));
        assertTrue(jar.getString("village.titres.dore").contains("Cadeau doré"));
    }

    @Test
    void cequeLeJoueurLit() throws Exception {
        YamlConfiguration jar = yaml(ressource("/messages.yml"));
        // Gain de 2 Flocons de village arrondi à 0, plafond atteint (village, au-dela 0,25)
        String barre = Messages.remplacer(jar.getString("flocons.gains-reduits"), "{montant}", 0, "{source}", "Cadeau", "{pourcent}", 25L);
        assertEquals("+0 Flocons ❄ (plafond du jour atteint, 25 % du gain jusqu'à minuit)", clair(barre));
        String chat = Messages.remplacer(jar.getString("flocons.plafond-atteint"), "{source}", "Cadeau", "{pourcent}", 25L);
        assertEquals("« SH » Plafond du jour atteint pour les Cadeau, la suite rapporte 25 % jusqu'à minuit (/flocons)", clair(chat));
        String zero = Messages.remplacer(jar.getString("flocons.plafond-atteint-zero"), "{source}", "Défi du Lutin");
        assertEquals("« SH » Plafond du jour atteint pour les Défi du Lutin, plus rien jusqu'à minuit (/flocons)", clair(zero));
        assertFalse(zero.contains("{"), "aucun marqueur laissé");
        // Titre du cadeau doré : les Flocons vraiment versés (6 au quart, 25 sous le plafond)
        assertEquals("+6 ❄", clair(Messages.remplacer(jar.getString("village.sous-titres.dore"), "{montant}", 6)));
        assertEquals("+25 ❄", clair(Messages.remplacer(jar.getString("village.sous-titres.dore"), "{montant}", 25)));
    }

    /** Un messages.yml de serveur en 2.3.0 reçoit tout seul les textes nouveaux, sans toucher à ce qu'il a. */
    @Test
    void lesTextesNouveauxSontAjoutesAuFichierDuServeur() throws Exception {
        String jar = ressource("/messages.yml");
        String serveur = ressource("/messages-serveur-2.3.0.yml");
        assertNull(yaml(serveur).get("flocons.gains-reduits"));
        assertEquals("&eGros lot de Flocons !", yaml(serveur).getString("village.sous-titres.dore"));

        FusionYaml.Resultat r = FusionYaml.completer(serveur, jar, List.of(Messages.CONTENUS));
        assertNull(r.erreur);
        // 2.3.1 (plafond du jour) puis 2.4.0 (clicker : barre, fête, paliers, réveillé, boule dorée, classement, bonhomme
        // vivant ; tempête ; placeholder et commande de la tempête)
        assertEquals(List.of("clicker.barre-echarpe", "clicker.barre-tempete", "clicker.barre-cadeau", "clicker.fete",
                "clicker.palier", "clicker.paliers", "clicker.echarpe", "clicker.doree", "clicker.classement", "clicker.vivant",
                "grinch", "tempete",
                "flocons.gains-reduits", "flocons.plafond-atteint", "flocons.plafond-atteint-zero",
                "placeholders.tempete-en-cours", "placeholders.tempete-prochaine", "admin.tempete-usage",
                "admin.tempete-lancee", "admin.tempete-arretee", "admin.grinch-usage", "admin.grinch-lance",
                "admin.grinch-impossible", "admin.grinch-arrete", "admin.grinch-absent"), r.ajouts);

        YamlConfiguration apres = yaml(r.texte);
        YamlConfiguration modele = yaml(jar);
        for (String cle : r.ajouts) {
            assertTrue(apres.contains(cle, true), cle);
            assertEquals(modele.getString(cle), apres.getString(cle), cle);
        }
        // Ils sont dans le bloc flocons, après gains et avant sources, dans l'ordre du jar
        int gains = r.texte.indexOf("\n  gains:");
        int reduits = r.texte.indexOf("\n  gains-reduits:");
        int atteint = r.texte.indexOf("\n  plafond-atteint:");
        int zero = r.texte.indexOf("\n  plafond-atteint-zero:");
        int sources = r.texte.indexOf("\n  sources:");
        assertTrue(gains > 0 && gains < reduits && reduits < atteint && atteint < zero && zero < sources);
        // Le texte du serveur n'est pas touché : le sous-titre reste celui du serveur (le jar ne le change pas, village.sous-titres est du contenu)
        assertEquals("&eGros lot de Flocons !", apres.getString("village.sous-titres.dore"));
        assertEquals(yaml(serveur).getString("flocons.commande.plafond-atteint"), apres.getString("flocons.commande.plafond-atteint"));
        assertFalse(r.texte.contains("\r"), "fins de ligne du serveur gardées (LF)");

        // Deuxième lecture : plus rien à ajouter
        assertTrue(FusionYaml.completer(r.texte, jar, List.of(Messages.CONTENUS)).ajouts.isEmpty());
    }

    @Test
    void fichierDuServeurEnCrlfGardeSesFinsDeLigne() throws Exception {
        String jar = ressource("/messages.yml");
        String serveur = ressource("/messages-serveur-2.3.0.yml").replace("\n", "\r\n");
        FusionYaml.Resultat r = FusionYaml.completer(serveur, jar, List.of(Messages.CONTENUS));
        assertNull(r.erreur);
        assertEquals(25, r.ajouts.size());
        assertFalse(r.texte.replace("\r\n", "").contains("\n"), "aucun LF seul");
    }
}
