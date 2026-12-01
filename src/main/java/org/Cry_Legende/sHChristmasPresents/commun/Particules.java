package org.Cry_Legende.sHChristmasPresents.commun;

import org.Cry_Legende.sHChristmasPresents.NomsJeu;
import org.bukkit.Location;
import org.bukkit.Particle;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Particules lues en config : une ligne « NOM nombre [écart-x écart-y écart-z] [vitesse] » par particule, NOM étant
 * l'identifiant du jeu (minecraft:snowflake) ou l'ancien nom (SNOWFLAKE). Une ligne illisible est ignorée avec un
 * avertissement en console ; une particule qui demande une donnée (couleur, bloc…) n'est pas prise.
 */
public record Particules(List<Une> liste) {

    public static final Particules AUCUNE = new Particules(List.of());

    public record Une(Particle type, int nombre, double dx, double dy, double dz, double vitesse) {
    }

    public static Particules lire(List<String> lignes, Logger log, String ou) {
        List<Une> out = new ArrayList<>();
        for (String ligne : lignes) {
            if (ligne == null || ligne.isBlank()) {
                continue;
            }
            String[] p = ligne.trim().split("\\s+");
            Particle type = NomsJeu.particule(p[0], log, ou);
            if (type == null) {
                continue;
            }
            if (type.getDataType() != Void.class) {
                log.warning(ou + " : la particule " + p[0] + " demande une donnée (couleur, bloc...), ligne ignorée.");
                continue;
            }
            try {
                int nombre = p.length > 1 ? Integer.parseInt(p[1]) : 1;
                double dx = p.length > 2 ? Double.parseDouble(p[2]) : 0;
                double dy = p.length > 3 ? Double.parseDouble(p[3]) : dx;
                double dz = p.length > 4 ? Double.parseDouble(p[4]) : dx;
                double vitesse = p.length > 5 ? Double.parseDouble(p[5]) : 0;
                out.add(new Une(type, Math.max(0, nombre), dx, dy, dz, vitesse));
            } catch (NumberFormatException e) {
                log.warning(ou + " : ligne illisible « " + ligne + " », attendu « NOM nombre écart-x écart-y écart-z vitesse ».");
            }
        }
        return new Particules(List.copyOf(out));
    }

    /** Pour ce seul joueur. */
    public void jouerPour(org.bukkit.entity.Player joueur, Location lieu) {
        for (Une u : liste) {
            joueur.spawnParticle(u.type, lieu, u.nombre, u.dx, u.dy, u.dz, u.vitesse);
        }
    }

    public boolean vide() {
        return liste.isEmpty();
    }

    /** Pour tous les joueurs autour du lieu. */
    public void jouer(Location lieu) {
        if (lieu.getWorld() == null) {
            return;
        }
        for (Une u : liste) {
            lieu.getWorld().spawnParticle(u.type, lieu, u.nombre, u.dx, u.dy, u.dz, u.vitesse);
        }
    }
}
