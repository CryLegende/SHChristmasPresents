package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Objet3D;
import org.Cry_Legende.sHChristmasPresents.rendu.Piece;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Le petit nuage de neige au-dessus d'un bonhomme pendant la tempête : des boules blanches et un ventre gris. Il gonfle
 * en arrivant, flotte doucement, penche quand une rafale passe et fond à la fin. Les flocons qui en tombent sont des
 * particules lancées par la tempête. Fil principal.
 */
final class Nuage extends Objet3D {

    private static final Piece[] PIECES = pieces();
    private static final float CENTRE = 0.45f;

    private final long nait;
    private long dissoutA = -1;
    private long rafaleA = Long.MIN_VALUE / 2;
    private Vector3f rafale = new Vector3f();
    private boolean haut;

    /** @param bas centre du dessous du nuage */
    Nuage(Location bas, float lacet, float echelle, int portee, long maintenant) {
        super(bas.getWorld(), bas.getX(), bas.getY(), bas.getZ(), lacet, echelle, PIECES, 0, 0, portee);
        this.nait = maintenant;
        poserTout(new Vector3f(), 0.05f, 0);
    }

    Location bas() {
        return new Location(monde, x, y - 0.05, z);
    }

    /** Une rafale : le nuage penche dans cette direction (repère du monde, blocs) puis revient. */
    void rafale(Vector3f direction) {
        rafale = new Vector3f(direction);
        rafaleA = tick() + 1;
    }

    /** Commence à fondre ; vrai quand il peut être retiré. */
    boolean dissoudre(long maintenant) {
        if (dissoutA < 0) {
            dissoutA = maintenant;
            poserTout(new Vector3f(0, 0.2f, 0), 0.05f, 16);
        }
        return maintenant - dissoutA >= 17;
    }

    @Override
    protected void animer(long tick) {
        if (dissoutA >= 0) {
            return;
        }
        long t = tick - nait;
        if (t == 1) {
            poserTout(new Vector3f(), 1f, 15);
            return;
        }
        if (tick == rafaleA) {
            poserTout(versModele(rafale), 1f, 3);
            return;
        }
        if (tick == rafaleA + 3) {
            poserTout(new Vector3f(), 1f, 12);
            return;
        }
        if (t > 16 && tick > rafaleA + 15 && t % 20 == 0) {
            haut = !haut;
            poserTout(new Vector3f(0, haut ? 0.07f : -0.07f, 0), 1f, 20);
        }
    }

    /** Un décalage du repère du monde ramené dans celui du modèle (le nuage est tourné, l'échelle le réduit). */
    private Vector3f versModele(Vector3f monde) {
        return orientation().conjugate().transform(new Vector3f(monde)).div(Math.max(0.01f, echelle()));
    }

    private void poserTout(Vector3f decalage, float k, int ticks) {
        for (int i = 0; i < PIECES.length; i++) {
            Matrix4f m = new Matrix4f().translate(decalage).translate(0, CENTRE, 0).scale(k).translate(0, -CENTRE, 0)
                    .mul(PIECES[i].matrice());
            poser(i, placer(Affine.of(m)), ticks);
        }
    }

    private static Piece[] pieces() {
        List<Piece> p = new ArrayList<>();
        // Dessous bosselé, gris clair (l'ombre du nuage vue du sol)
        boite(p, Material.LIGHT_GRAY_WOOL, -0.45f, 0.17f, 0.05f, 0.75f, 0.34f, 0.70f);
        boite(p, Material.LIGHT_GRAY_WOOL, 0.45f, 0.15f, -0.05f, 0.80f, 0.30f, 0.75f);
        boite(p, Material.LIGHT_GRAY_WOOL, 0.02f, 0.12f, 0.25f, 0.60f, 0.24f, 0.45f);
        // Corps blanc
        boite(p, Material.WHITE_WOOL, 0, 0.42f, 0, 1.70f, 0.36f, 0.95f);
        // Bosses du dessus et des côtés, de tailles et de hauteurs différentes
        boite(p, Material.WHITE_WOOL, -0.50f, 0.70f, 0.02f, 0.80f, 0.60f, 0.80f);
        boite(p, Material.WHITE_WOOL, 0.30f, 0.80f, -0.05f, 0.90f, 0.75f, 0.85f);
        boite(p, Material.SNOW_BLOCK, -0.05f, 1.00f, -0.20f, 0.55f, 0.50f, 0.55f);
        boite(p, Material.WHITE_WOOL, 0.90f, 0.52f, 0.10f, 0.60f, 0.50f, 0.60f);
        boite(p, Material.WHITE_WOOL, -1.00f, 0.50f, -0.10f, 0.55f, 0.45f, 0.55f);
        boite(p, Material.SNOW_BLOCK, 0.55f, 0.62f, 0.40f, 0.50f, 0.42f, 0.36f);
        return p.toArray(new Piece[0]);
    }

    private static void boite(List<Piece> p, Material m, float cx, float cy, float cz, float sx, float sy, float sz) {
        Matrix4f mat = new Matrix4f().translate(cx, cy, cz).scale(sx, sy, sz).translate(-0.5f, -0.5f, -0.5f);
        p.add(Piece.bloc(Bukkit.createBlockData(m), mat, "nuage"));
    }
}
