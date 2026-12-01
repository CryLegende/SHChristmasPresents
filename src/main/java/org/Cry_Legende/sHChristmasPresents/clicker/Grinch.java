package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Objet3D;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.joml.Vector3f;

import java.util.function.BiConsumer;

/**
 * Le Grinch voleur, montré par paquets : il avance lentement au sol vers sa cible à pas de loup (penché, bras qui se
 * balancent), tend les bras pour voler une carotte, recule d'un coup quand on le touche, tourne sur lui-même quand il
 * est attrapé, court pour s'enfuir, puis rapetisse et disparaît. Une image toutes les 4 ticks (le client lisse), la
 * zone de clic le suit. Fil principal.
 */
final class Grinch extends Objet3D {

    enum Etat { MARCHE, VOLE, ATTRAPE, FUIT, PART }

    /** Hauteur du sol sous (x, z), près de la hauteur donnée. */
    interface Sol {
        double y(double x, double z, double pres);
    }

    private static final int PAS = 4;
    private static final float TOURNE_MAX = 30;

    private final ModeleGrinch modele;
    private final BiConsumer<Grinch, Player> auClic;
    private final Sol sol;
    private double px;
    private double py;
    private double pz;
    private float lacet;
    private double cx;
    private double cz;
    private double vitesse = 1.0;
    private boolean enRoute;
    private Etat etat = Etat.MARCHE;
    private long etatA;
    private long toucheA = Long.MIN_VALUE / 2;
    private int carottes;
    private int phase;
    private float echelle = 0.05f;

    Grinch(Location depart, ModeleGrinch modele, int portee, Sol sol, BiConsumer<Grinch, Player> auClic) {
        super(depart.getWorld(), depart.getX(), depart.getY(), depart.getZ(), 0, 1f, modele.pieces, 1.0f,
                Math.max(1.6f, modele.hauteur + 0.1f), portee);
        this.modele = modele;
        this.sol = sol;
        this.auClic = auClic;
        this.px = depart.getX();
        this.py = depart.getY();
        this.pz = depart.getZ();
        this.cx = px;
        this.cz = pz;
        envoyer(poseDe(0), 0);
    }

    // ---- ce que la chasse lui demande

    /** Marche (ou court, selon l'état) vers ce point du sol. */
    void allerVers(double x, double z, double blocsParSeconde) {
        cx = x;
        cz = z;
        vitesse = blocsParSeconde;
        enRoute = true;
    }

    boolean arrive() {
        return !enRoute;
    }

    /** Tend les bras vers ce point pour y prendre une carotte (la chasse ajoute la carotte au sac). */
    void voler(double x, double z) {
        lacet = (float) Math.toDegrees(Math.atan2(x - px, z - pz));
        etat = Etat.VOLE;
        etatA = tick();
        enRoute = false;
    }

    void marcher() {
        etat = Etat.MARCHE;
        etatA = tick();
    }

    void fuir(double x, double z, double blocsParSeconde) {
        etat = Etat.FUIT;
        etatA = tick();
        allerVers(x, z, blocsParSeconde);
    }

    void attraper() {
        etat = Etat.ATTRAPE;
        etatA = tick();
        enRoute = false;
    }

    /** Rapetisse et disparaît ; vrai quand il peut être retiré. */
    boolean partir() {
        if (etat != Etat.PART) {
            etat = Etat.PART;
            etatA = tick();
        }
        return tick() - etatA >= 12;
    }

    void carottes(int n) {
        carottes = Math.max(0, Math.min(3, n));
    }

    /** Un coup qui compte : il recule d'un coup (au plus toutes les 8 ticks). */
    void touche() {
        if (tick() - toucheA >= 8) {
            toucheA = tick();
            envoyer(poseDe(phase), 2);
        }
    }

    Etat etat() {
        return etat;
    }

    long depuis() {
        return tick() - etatA;
    }

    Location position() {
        return new Location(monde, px, py, pz);
    }

    Location tete() {
        return new Location(monde, px, py + modele.hauteur * 0.9, pz);
    }

    // ---- animation

    @Override
    protected void clic(Player joueur, boolean gauche) {
        if (etat != Etat.ATTRAPE && etat != Etat.PART) {
            auClic.accept(this, joueur);
        }
    }

    @Override
    protected void animer(long tick) {
        if (tick % PAS != 0) {
            return;
        }
        if (enRoute && (etat == Etat.MARCHE || etat == Etat.FUIT)) {
            double dx = cx - px, dz = cz - pz;
            double d = Math.hypot(dx, dz);
            double pas = vitesse * PAS / 20.0;
            if (d <= pas) {
                px = cx;
                pz = cz;
                enRoute = false;
            } else {
                px += dx / d * pas;
                pz += dz / d * pas;
            }
            // Tourner vers la marche, sans demi-tour d'un coup (le client couperait les coins)
            float voulu = (float) Math.toDegrees(Math.atan2(dx, dz));
            float ecart = (((voulu - lacet) % 360) + 540) % 360 - 180;
            lacet += Math.max(-TOURNE_MAX, Math.min(TOURNE_MAX, ecart));
            py = sol.y(px, pz, py);
            phase++;
        }
        if (etat == Etat.ATTRAPE) {
            lacet += 40;
        }
        if (echelle < 1 && etat != Etat.PART) {
            echelle = 1;
        }
        envoyer(poseDe(phase), PAS);
        deplacerZone(px, py, pz);
    }

    private ModeleGrinch.Pose poseDe(int f) {
        ModeleGrinch.Pose p = new ModeleGrinch.Pose();
        p.lacet = lacet;
        p.carottes = carottes;
        p.echelle = etat == Etat.PART ? 0.05f : echelle;
        boolean bouge = enRoute && (etat == Etat.MARCHE || etat == Etat.FUIT);
        int image = Math.floorMod(f, 4);
        float jambes = etat == Etat.FUIT ? 34 : 22;
        float bras = etat == Etat.FUIT ? 26 : 14;
        switch (etat) {
            case MARCHE, FUIT -> {
                p.penche = etat == Etat.FUIT ? 18 : 10;
                if (bouge) {
                    float s = image == 0 ? 1 : image == 2 ? -1 : 0;
                    p.jambeD = -jambes * s;
                    p.jambeG = jambes * s;
                    p.brasD = bras * s;
                    p.brasG = -bras * s;
                    p.bond = image % 2 == 1 ? 0.06f : 0f;
                    p.roulis = 3 * s;
                }
                p.teteLacet = (float) (10 * Math.sin(f * 0.35));
            }
            case VOLE -> {
                p.penche = 16;
                p.brasD = -70;
                p.brasG = -70;
                p.teteTangage = 12;
            }
            case ATTRAPE -> {
                p.roulis = (f % 2 == 0) ? 10 : -10;
                p.brasD = -100;
                p.brasG = -100;
                p.teteTangage = -10;
            }
            case PART -> {
                p.bond = 0.4f;
            }
        }
        if (tick() - toucheA < 4) {
            p.penche -= 22;
            p.bond += 0.1f;
            p.brasD -= 40;
            p.brasG -= 40;
        }
        return p;
    }

    /** Toutes les pièces à la pose donnée, décalées de la place du Grinch au point d'apparition. */
    private void envoyer(ModeleGrinch.Pose p, int ticks) {
        Affine[] a = modele.poses(p);
        Vector3f decalage = new Vector3f((float) (px - x), (float) (py - y), (float) (pz - z));
        for (int i = 0; i < a.length; i++) {
            poser(i, placer(a[i]).shifted(decalage), ticks);
        }
    }
}
