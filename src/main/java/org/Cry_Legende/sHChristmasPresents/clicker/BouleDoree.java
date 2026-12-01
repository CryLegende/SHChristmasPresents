package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Objet3D;
import org.Cry_Legende.sHChristmasPresents.rendu.Piece;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * La boule dorée : une petite boule de Noël en or (trois boîtes croisées, une attache et un anneau), qui tourne, flotte
 * et brille. Seul son joueur la voit et peut la toucher. Elle grossit en apparaissant et rapetisse en partant. Fil
 * principal.
 */
final class BouleDoree extends Objet3D {

    private static final Piece[] PIECES = pieces();
    /** Hauteur du modèle à l'échelle 1 (pied à l'origine). */
    static final float HAUTEUR = 0.42f;

    private final UUID proprietaire;
    private final int couleur;
    private final BiConsumer<BouleDoree, Player> auClic;
    private final long fin;
    private long partA = -1;
    private int etape;

    /**
     * @param lieu  centre de la boule
     * @param duree ticks avant qu'elle reparte
     */
    BouleDoree(Location lieu, float taille, UUID proprietaire, int couleur, long maintenant, int duree,
               BiConsumer<BouleDoree, Player> auClic) {
        super(lieu.getWorld(), lieu.getX(), lieu.getY() - HAUTEUR * taille / 2, lieu.getZ(), 0, taille, PIECES,
                Math.max(0.45f, 1.6f * taille), Math.max(0.45f, 1.6f * taille), 32);
        this.proprietaire = proprietaire;
        this.couleur = couleur;
        this.auClic = auClic;
        this.fin = maintenant + duree;
        for (int i = 0; i < PIECES.length; i++) {
            poser(i, echelle(i, 0.15f, 0), 0);
        }
        // Zone de clic centrée sur la boule, plus grande qu'elle (on la touche sans viser au pixel)
        float zone = Math.max(0.45f, 1.6f * taille);
        deplacerZone(lieu.getX(), lieu.getY() - zone / 2, lieu.getZ());
    }

    UUID proprietaire() {
        return proprietaire;
    }

    /** Vrai une fois son temps passé. */
    boolean finie(long maintenant) {
        return maintenant >= fin;
    }

    /** Commence à repartir (rapetisse) ; vrai quand elle peut être retirée. */
    boolean partir(long maintenant) {
        if (partA < 0) {
            partA = maintenant;
            for (int i = 0; i < PIECES.length; i++) {
                poser(i, echelle(i, 0.05f, etape * 90), 4);
            }
        }
        return maintenant - partA >= 5;
    }

    Location centre() {
        return new Location(monde, x, y + HAUTEUR * echelle() / 2, z);
    }

    @Override
    protected boolean visiblePour(Player joueur) {
        return joueur.getUniqueId().equals(proprietaire);
    }

    @Override
    protected void apresMontrer(Player joueur) {
        for (int i = 0; i < PIECES.length; i++) {
            lueurPour(joueur, i, true, couleur);
            poserPour(joueur, i, echelle(i, 1f, 0), 4);
        }
    }

    @Override
    protected void clic(Player joueur, boolean gauche) {
        if (partA < 0 && joueur.getUniqueId().equals(proprietaire)) {
            auClic.accept(this, joueur);
        }
    }

    @Override
    protected void animer(long tick) {
        if (partA >= 0 || tick % 8 != 0) {
            return;
        }
        // Un quart de tour toutes les 8 ticks, et un léger flottement
        etape++;
        for (int i = 0; i < PIECES.length; i++) {
            poser(i, echelle(i, 1f, etape * 90), 8);
        }
    }

    /** Pose de la pièce i : tournée de lacet degrés autour de l'axe, réduite autour du centre, montée ou descendue. */
    private Affine echelle(int i, float k, float lacet) {
        float flotte = (etape % 2 == 0 ? 0.03f : -0.03f);
        Matrix4f m = new Matrix4f().translate(0, HAUTEUR / 2 + flotte, 0)
                .rotateY((float) Math.toRadians(lacet)).scale(k).translate(0, -HAUTEUR / 2, 0)
                .mul(PIECES[i].matrice());
        return placer(Affine.of(m));
    }

    private static Piece[] pieces() {
        List<Piece> p = new ArrayList<>();
        float c = 0.15f;
        boite(p, Material.GOLD_BLOCK, 0, c, 0, 0.30f, 0.22f, 0.22f);
        boite(p, Material.GOLD_BLOCK, 0, c, 0, 0.22f, 0.30f, 0.22f);
        boite(p, Material.GOLD_BLOCK, 0, c, 0, 0.22f, 0.22f, 0.30f);
        boite(p, Material.IRON_BLOCK, 0, 0.325f, 0, 0.10f, 0.05f, 0.10f);
        boite(p, Material.IRON_BLOCK, 0, 0.375f, 0, 0.035f, 0.06f, 0.035f);
        return p.toArray(new Piece[0]);
    }

    private static void boite(List<Piece> p, Material m, float cx, float cy, float cz, float sx, float sy, float sz) {
        Matrix4f mat = new Matrix4f().translate(cx, cy, cz).scale(sx, sy, sz).translate(-0.5f, -0.5f, -0.5f);
        p.add(Piece.bloc(Bukkit.createBlockData(m), mat, "boule"));
    }
}
