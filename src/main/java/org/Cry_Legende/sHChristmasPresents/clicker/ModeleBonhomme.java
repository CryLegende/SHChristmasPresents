package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Piece;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Le bonhomme de neige du clicker, en block displays : trois boules de neige carrées, écharpe rouge (tour de cou,
 * nœud, pan), boutons, visage (yeux, carotte, sourire), chapeau haut de forme, bras en bois, et la neige que la
 * tempête dépose sur le chapeau et l'écharpe (cachée hors tempête). Pied à l'origine, devant vers +z, environ 2,25
 * blocs de haut. Groupes : corps, echarpe, tete (pivot au cou), tete-yeux, tete-nez, neige-tete, neige-corps, bras-g
 * et bras-d (pivot à l'épaule). Une {@link Pose} donne la transformation de chaque pièce dans le repère du modèle.
 */
final class ModeleBonhomme {

    static final float HAUTEUR = 2.25f;
    static final float LARGEUR = 1.0f;
    /** Images du repos (une toutes les PAS ticks, en boucle). */
    static final int IMAGES_REPOS = 8;
    static final int PAS = 10;

    private static final Vector3f COU = new Vector3f(0, 1.40f, 0);
    private static final Vector3f EPAULE_G = new Vector3f(-0.29f, 1.13f, 0);
    private static final Vector3f EPAULE_D = new Vector3f(0.29f, 1.13f, 0);
    /** Écart (blocs) qui garde la neige au-dessus de ce qu'elle couvre, sans faces confondues. */
    private static final float JEU = 0.003f;
    /** Échelle d'une pièce cachée. */
    private static final float CACHE = 0.001f;

    final Piece[] pieces;
    /** Indices des pièces de l'écharpe (contour de l'écharpe ×2). */
    final int[] echarpe;
    /** Vrai pour les pièces qui tournent avec la tête (tête, visage, chapeau, neige du chapeau). */
    final boolean[] tete;
    /** Centre de chaque pièce dans son propre repère (yeux, nez et neige se réduisent autour de lui). */
    private final Vector3f[] centres;
    private final Vector3f[] bases;

    /** Ce qui fait la pose d'un bonhomme ; une copie se modifie sans toucher l'originale. */
    static final class Pose {
        Vector3f corps = new Vector3f(1, 1, 1);
        float hauteur;
        float tour;
        float corpsLacet;
        float teteLacet;
        float teteRoulis;
        float teteTangage;
        float brasG;
        float brasD;
        float yeux = 1;
        float nez = 1;
        float neige;

        Pose copie() {
            Pose p = new Pose();
            p.corps = new Vector3f(corps);
            p.hauteur = hauteur;
            p.tour = tour;
            p.corpsLacet = corpsLacet;
            p.teteLacet = teteLacet;
            p.teteRoulis = teteRoulis;
            p.teteTangage = teteTangage;
            p.brasG = brasG;
            p.brasD = brasD;
            p.yeux = yeux;
            p.nez = nez;
            p.neige = neige;
            return p;
        }

        /** Clé de cache : la pose arrondie (0,5° et 1/100 de bloc). */
        String cle() {
            return Math.round(corps.x * 100) + "," + Math.round(corps.y * 100) + "," + Math.round(corps.z * 100) + ","
                    + Math.round(hauteur * 100) + "," + Math.round(tour * 2) + "," + Math.round(corpsLacet * 2) + ","
                    + Math.round(teteLacet * 2) + "," + Math.round(teteRoulis * 2) + "," + Math.round(teteTangage * 2) + ","
                    + Math.round(brasG * 2) + "," + Math.round(brasD * 2) + "," + Math.round(yeux * 100) + ","
                    + Math.round(nez * 100) + "," + Math.round(neige * 100);
        }
    }

    ModeleBonhomme() {
        List<Piece> p = new ArrayList<>();
        // Corps : deux boules carrées, comme un bonhomme de neige du jeu
        boite(p, "corps", Material.SNOW_BLOCK, 0, 0.39f, 0, 0.80f, 0.78f, 0.80f, 0, 0, 0);
        boite(p, "corps", Material.SNOW_BLOCK, 0, 1.06f, 0, 0.62f, 0.60f, 0.62f, 0, 0, 0);
        // Boutons : petits carrés plats, comme les yeux
        for (float by : new float[]{0.92f, 1.06f, 1.20f}) {
            boite(p, "corps", Material.COAL_BLOCK, 0, by, 0.322f, 0.08f, 0.08f, 0.03f, 0, 0, 0);
        }
        // Écharpe : un tour de cou plus large que les deux boules, un nœud devant à droite et un pan qui tombe
        // devant la boule du milieu (posé sur sa face, pas dedans)
        boite(p, "echarpe", Material.RED_WOOL, 0, 1.38f, 0, 0.68f, 0.12f, 0.68f, 0, 0, 0);
        boite(p, "echarpe", Material.RED_WOOL, 0.17f, 1.37f, 0.355f, 0.15f, 0.13f, 0.05f, 0, 0, 0);
        boite(p, "echarpe", Material.RED_WOOL, 0.19f, 1.19f, 0.338f, 0.13f, 0.30f, 0.04f, 0, 0, -8);
        // Tête
        boite(p, "tete", Material.SNOW_BLOCK, 0, 1.63f, 0, 0.48f, 0.46f, 0.48f, 0, 0, 0);
        boite(p, "tete-yeux", Material.COAL_BLOCK, -0.10f, 1.69f, 0.243f, 0.07f, 0.07f, 0.03f, 0, 0, 0);
        boite(p, "tete-yeux", Material.COAL_BLOCK, 0.10f, 1.69f, 0.243f, 0.07f, 0.07f, 0.03f, 0, 0, 0);
        boite(p, "tete-nez", Material.ORANGE_CONCRETE, 0, 1.615f, 0.35f, 0.06f, 0.06f, 0.22f, 8, 0, 0);
        boite(p, "tete", Material.COAL_BLOCK, -0.10f, 1.55f, 0.243f, 0.045f, 0.045f, 0.03f, 0, 0, 0);
        boite(p, "tete", Material.COAL_BLOCK, -0.035f, 1.527f, 0.243f, 0.045f, 0.045f, 0.03f, 0, 0, 0);
        boite(p, "tete", Material.COAL_BLOCK, 0.035f, 1.527f, 0.243f, 0.045f, 0.045f, 0.03f, 0, 0, 0);
        boite(p, "tete", Material.COAL_BLOCK, 0.10f, 1.55f, 0.243f, 0.045f, 0.045f, 0.03f, 0, 0, 0);
        boite(p, "tete", Material.BLACK_CONCRETE, 0, 1.88f, 0, 0.58f, 0.04f, 0.58f, 0, 0, 0);
        boite(p, "tete", Material.BLACK_CONCRETE, 0, 2.07f, 0, 0.36f, 0.34f, 0.36f, 0, 0, 0);
        boite(p, "tete", Material.RED_CONCRETE, 0, 1.93f, 0, 0.37f, 0.06f, 0.37f, 0, 0, 0);
        // Neige de la tempête : sur le haut du chapeau, sur son bord et sur le tour de cou de l'écharpe
        boite(p, "neige-tete", Material.SNOW_BLOCK, 0, 2.24f + 0.06f + JEU, 0, 0.42f, 0.12f, 0.42f, 0, 0, 0);
        boite(p, "neige-tete", Material.SNOW_BLOCK, 0, 1.90f + 0.02f + JEU, 0, 0.64f, 0.04f, 0.64f, 0, 0, 0);
        boite(p, "neige-corps", Material.SNOW_BLOCK, 0, 1.44f + 0.03f + JEU, 0, 0.74f, 0.06f, 0.74f, 0, 0, 0);
        // Bras : un bâton depuis l'épaule, levé de 55° vers l'extérieur, et un petit doigt au bout
        bras(p, "bras-g", EPAULE_G, 55);
        bras(p, "bras-d", EPAULE_D, -55);
        this.pieces = p.toArray(new Piece[0]);
        List<Integer> e = new ArrayList<>();
        this.centres = new Vector3f[pieces.length];
        this.bases = new Vector3f[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            if (pieces[i].groupe().equals("echarpe")) {
                e.add(i);
            }
            centres[i] = pieces[i].matrice().transformPosition(new Vector3f(0.5f, 0.5f, 0.5f));
            bases[i] = pieces[i].matrice().transformPosition(new Vector3f(0.5f, 0f, 0.5f));
        }
        this.echarpe = e.stream().mapToInt(Integer::intValue).toArray();
        this.tete = new boolean[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            String g = pieces[i].groupe();
            tete[i] = g.startsWith("tete") || g.equals("neige-tete");
        }
    }

    /** Pose de repos : le bonhomme regarde autour de lui et balance les bras (image f sur IMAGES_REPOS). */
    static Pose repos(Pose base, int f, float ampleurTete) {
        Pose p = base.copie();
        double phi = 2 * Math.PI * f / IMAGES_REPOS;
        p.teteLacet += (float) (ampleurTete * Math.sin(phi));
        p.teteRoulis += (float) (4 * Math.sin(phi + Math.PI / 2));
        p.brasG += (float) (7 * Math.sin(phi + Math.PI / 3));
        p.brasD += (float) (-7 * Math.sin(phi + Math.PI));
        return p;
    }

    /** Écrasé au clic : plus large, plus bas, bras baissés, tête qui plonge. */
    static Pose ecrase(Pose base) {
        Pose p = base.copie();
        p.corps.mul(1.07f, 0.88f, 1.07f);
        p.brasG -= 30;
        p.brasD += 30;
        p.teteTangage -= 8;
        return p;
    }

    /** Étiré après l'écrasement, avant le retour. */
    static Pose etire(Pose base) {
        Pose p = base.copie();
        p.corps.mul(0.97f, 1.06f, 0.97f);
        p.brasG -= 10;
        p.brasD += 10;
        p.teteTangage += 4;
        return p;
    }

    /** Transformation de chaque pièce pour cette pose, dans le repère du modèle. */
    Affine[] poses(Pose pose) {
        Affine[] out = new Affine[pieces.length];
        Matrix4f corps = new Matrix4f().translate(0, pose.hauteur, 0)
                .rotateY((float) Math.toRadians(pose.tour + pose.corpsLacet)).scale(pose.corps);
        Matrix4f tete = autour(COU, new Matrix4f().rotateY((float) Math.toRadians(pose.teteLacet))
                .rotateZ((float) Math.toRadians(pose.teteRoulis)).rotateX((float) Math.toRadians(pose.teteTangage)));
        for (int i = 0; i < pieces.length; i++) {
            String g = pieces[i].groupe();
            Matrix4f m = new Matrix4f(corps);
            switch (g) {
                case "tete", "tete-yeux", "tete-nez", "neige-tete" -> m.mul(tete);
                case "bras-g" -> m.mul(autour(EPAULE_G, new Matrix4f().rotateZ((float) Math.toRadians(pose.brasG))));
                case "bras-d" -> m.mul(autour(EPAULE_D, new Matrix4f().rotateZ((float) Math.toRadians(pose.brasD))));
                default -> {
                }
            }
            switch (g) {
                case "tete-yeux" -> m.mul(echelleAutour(centres[i], 1, Math.max(0.05f, pose.yeux), 1));
                case "tete-nez" -> m.mul(echelleAutour(centres[i], visible(pose.nez), visible(pose.nez), visible(pose.nez)));
                case "neige-tete", "neige-corps" -> {
                    float n = visible(pose.neige);
                    float cote = n <= CACHE ? CACHE : 1;
                    m.mul(echelleAutour(bases[i], cote, n, cote));
                }
                default -> {
                }
            }
            m.mul(pieces[i].matrice());
            out[i] = Affine.of(m);
        }
        return out;
    }

    /** Sous 2 %, la pièce disparaît (échelle d'un millième : une échelle nulle n'a pas de décomposition). */
    private static float visible(float v) {
        return v < 0.02f ? CACHE : Math.min(1f, v);
    }

    private static Matrix4f autour(Vector3f pivot, Matrix4f rotation) {
        return new Matrix4f().translate(pivot).mul(rotation).translate(-pivot.x, -pivot.y, -pivot.z);
    }

    private static Matrix4f echelleAutour(Vector3f pivot, float sx, float sy, float sz) {
        return new Matrix4f().translate(pivot).scale(sx, sy, sz).translate(-pivot.x, -pivot.y, -pivot.z);
    }

    /** Une boîte de taille (sx, sy, sz) centrée en (cx, cy, cz), tournée autour de son centre (degrés, X puis Y puis Z). */
    private static void boite(List<Piece> p, String groupe, Material m, float cx, float cy, float cz,
                              float sx, float sy, float sz, float rx, float ry, float rz) {
        Matrix4f mat = new Matrix4f().translate(cx, cy, cz)
                .rotateY((float) Math.toRadians(ry)).rotateX((float) Math.toRadians(rx)).rotateZ((float) Math.toRadians(rz))
                .scale(sx, sy, sz).translate(-0.5f, -0.5f, -0.5f);
        p.add(Piece.bloc(Bukkit.createBlockData(m), mat, groupe));
    }

    private static void bras(List<Piece> p, String groupe, Vector3f epaule, float angle) {
        double a = Math.toRadians(angle);
        float dx = (float) -Math.sin(a), dy = (float) Math.cos(a);
        float longueur = 0.62f;
        boite(p, groupe, Material.STRIPPED_SPRUCE_LOG, epaule.x + dx * longueur / 2, epaule.y + dy * longueur / 2, 0,
                0.06f, longueur, 0.06f, 0, 0, angle);
        float bout = longueur * 0.8f;
        double b = Math.toRadians(angle * 0.4f);
        float ex = epaule.x + dx * bout, ey = epaule.y + dy * bout;
        float fx = (float) -Math.sin(b), fy = (float) Math.cos(b);
        boite(p, groupe, Material.STRIPPED_SPRUCE_LOG, ex + fx * 0.08f, ey + fy * 0.08f, 0, 0.045f, 0.17f, 0.045f, 0, 0, angle * 0.4f);
    }
}
