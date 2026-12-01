package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Objet3D;
import org.Cry_Legende.sHChristmasPresents.rendu.Piece;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Une boule de neige gagnée qui sort du bonhomme et vole en cloche jusqu'au joueur (lui seul la voit). Les boules sont
 * données au joueur avant l'envol : ceci n'est qu'un effet. Trois tronçons de 4 ticks, puis elle disparaît. Fil
 * principal.
 */
final class BouleVolante extends Objet3D {

    private static final Piece[] PIECES = {Piece.bloc(Bukkit.createBlockData(Material.SNOW_BLOCK),
            new Matrix4f().rotateY((float) Math.toRadians(45)).rotateX((float) Math.toRadians(35))
                    .scale(0.13f).translate(-0.5f, -0.5f, -0.5f), "boule")};
    static final int DUREE = 13;

    private final UUID proprietaire;
    private final Vector3f vers;
    private final long depart;
    private final float monte;
    private int troncon = -1;

    /**
     * @param depart tick où elle s'envole
     * @param vers   arrivée (poitrine du joueur), relative au point de départ
     */
    BouleVolante(Location de, Vector3f vers, UUID proprietaire, long depart, float monte) {
        super(de.getWorld(), de.getX(), de.getY(), de.getZ(), 0, 1f, PIECES, 0, 0, 24);
        this.vers = vers;
        this.proprietaire = proprietaire;
        this.depart = depart;
        this.monte = monte;
        poser(0, etape(0), 0);
    }

    UUID proprietaire() {
        return proprietaire;
    }

    /** Vrai quand elle est arrivée. */
    boolean arrivee(long tick) {
        return tick >= depart + DUREE;
    }

    @Override
    protected boolean visiblePour(Player joueur) {
        return joueur.getUniqueId().equals(proprietaire);
    }

    @Override
    protected void animer(long tick) {
        long t = tick - depart;
        int k = t < 0 ? -1 : (int) (t / 4);
        if (k == troncon || k > 2) {
            return;
        }
        troncon = k;
        if (k >= 0) {
            poser(0, etape(k + 1), 4);
        }
    }

    /** Position au point n sur 3 du trajet : ligne droite vers le joueur, relevée en cloche. */
    private Affine etape(int n) {
        float s = n / 3f;
        Vector3f p = new Vector3f(vers).mul(s);
        p.y += monte * 4 * s * (1 - s);
        float taille = n == 3 ? 0.4f : 1f;
        Matrix4f m = new Matrix4f().translate(p).rotateY((float) Math.toRadians(90 * n)).scale(taille)
                .mul(PIECES[0].matrice());
        return placer(Affine.of(m));
    }
}
