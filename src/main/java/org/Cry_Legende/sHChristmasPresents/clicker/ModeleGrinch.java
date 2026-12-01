package org.Cry_Legende.sHChristmasPresents.clicker;

import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Piece;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Le Grinch voleur : les têtes peintes du PNJ de la boutique (modeles/grinch.yml), un sac brun dans le dos et trois
 * carottes qui en dépassent une à une. Pied à l'origine, devant vers +z. Groupes : corps, buste, tete, bras-d, bras-g,
 * jambe-d, jambe-g, sac, carotte-1 à 3. Une {@link Pose} donne la transformation de chaque pièce dans le repère du modèle.
 */
final class ModeleGrinch {

    /** Ce qui fait la pose du Grinch (degrés, blocs). */
    static final class Pose {
        float lacet;
        float penche;
        float roulis;
        float bond;
        float jambeD;
        float jambeG;
        float brasD;
        float brasG;
        float teteLacet;
        float teteTangage;
        float echelle = 1;
        int carottes;
    }

    final Piece[] pieces;
    final float hauteur;
    private final String[] groupes;
    private final Map<String, Vector3f> pivots = new HashMap<>();
    private final Vector3f[] centres;

    private ModeleGrinch(List<Piece> liste, Map<String, Vector3f> pivotsLus) {
        // Recentrage : pied du modèle à l'origine, centré en x et z ; les pivots suivent
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (Piece p : liste) {
            if (!p.tete()) {
                continue;
            }
            for (Vector3f c : p.coins()) {
                minX = Math.min(minX, c.x); maxX = Math.max(maxX, c.x);
                minY = Math.min(minY, c.y); maxY = Math.max(maxY, c.y);
                minZ = Math.min(minZ, c.z); maxZ = Math.max(maxZ, c.z);
            }
        }
        Vector3f decalage = new Vector3f(-(minX + maxX) / 2f, -minY, -(minZ + maxZ) / 2f);
        Matrix4f recentrage = new Matrix4f().translation(decalage);
        List<Piece> toutes = new ArrayList<>();
        for (Piece p : liste) {
            toutes.add(p.tete() ? p.avec(new Matrix4f(recentrage).mul(p.matrice()), p.groupe()) : p);
        }
        this.hauteur = maxY - minY;
        for (Map.Entry<String, Vector3f> e : pivotsLus.entrySet()) {
            pivots.put(e.getKey(), new Vector3f(e.getValue()).add(decalage));
        }
        // Sac brun dans le dos, attache sombre, trois carottes qui dépassent (cachées tant que rien n'est volé)
        float hautSac = hauteur * 0.56f;
        boite(toutes, "sac", Material.BROWN_WOOL, 0, hautSac, -0.24f, 0.44f, 0.48f, 0.30f, 0, 0, 0);
        boite(toutes, "sac", Material.SPRUCE_PLANKS, 0, hautSac + 0.25f, -0.24f, 0.30f, 0.05f, 0.20f, 0, 0, 0);
        float[][] carottes = {{-0.10f, -0.20f, -12}, {0.0f, -0.27f, 6}, {0.11f, -0.19f, 15}};
        for (int i = 0; i < carottes.length; i++) {
            String g = "carotte-" + (i + 1);
            float x = carottes[i][0], z = carottes[i][1], r = carottes[i][2];
            boite(toutes, g, Material.ORANGE_CONCRETE, x, hautSac + 0.36f, z, 0.06f, 0.24f, 0.06f, 0, 0, r);
            boite(toutes, g, Material.GREEN_CONCRETE, x - (float) Math.sin(Math.toRadians(r)) * 0.14f, hautSac + 0.50f, z,
                    0.08f, 0.07f, 0.08f, 0, 0, r);
        }
        this.pieces = toutes.toArray(new Piece[0]);
        this.groupes = new String[pieces.length];
        this.centres = new Vector3f[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            groupes[i] = pieces[i].groupe();
            centres[i] = pieces[i].bloc() ? pieces[i].matrice().transformPosition(new Vector3f(0.5f, 0.5f, 0.5f))
                    : pieces[i].matrice().transformPosition(new Vector3f(0, -0.25f, 0));
        }
    }

    /** Lit modeles/grinch.yml (dossier du plugin, sinon celui du jar) ; null s'il est illisible. */
    static ModeleGrinch lire(YamlConfiguration yaml, Logger log) {
        List<Piece> liste = new ArrayList<>();
        for (Map<?, ?> m : yaml.getMapList("pieces")) {
            Object tex = m.get("texture");
            float[] t = nombres(m.get("translation"), 3);
            float[] l = nombres(m.get("rotation-gauche"), 4);
            float[] s = nombres(m.get("echelle"), 3);
            float[] r = nombres(m.get("rotation-droite"), 4);
            if (tex == null || t == null || l == null || s == null || r == null) {
                log.warning("modeles/grinch.yml : pièce illisible ignorée (" + m.get("nom") + ")");
                continue;
            }
            Affine a = new Affine(new Vector3f(t[0], t[1], t[2]), new Quaternionf(l[0], l[1], l[2], l[3]),
                    new Vector3f(s[0], s[1], s[2]), new Quaternionf(r[0], r[1], r[2], r[3]));
            String groupe = m.get("groupe") == null ? "corps" : String.valueOf(m.get("groupe"));
            liste.add(Piece.objet(Material.PLAYER_HEAD, String.valueOf(tex), a.toMatrix(), groupe));
        }
        if (liste.isEmpty()) {
            return null;
        }
        Map<String, Vector3f> pivots = new HashMap<>();
        ConfigurationSection sp = yaml.getConfigurationSection("pivots");
        if (sp != null) {
            for (String cle : sp.getKeys(false)) {
                float[] v = nombres(sp.getList(cle), 3);
                if (v != null) {
                    pivots.put(cle, new Vector3f(v[0], v[1], v[2]));
                }
            }
        }
        return new ModeleGrinch(liste, pivots);
    }

    private static float[] nombres(Object o, int n) {
        if (!(o instanceof List<?> l) || l.size() < n) {
            return null;
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            if (!(l.get(i) instanceof Number x)) {
                return null;
            }
            out[i] = x.floatValue();
        }
        return out;
    }

    private Vector3f pivot(String nom) {
        Vector3f p = pivots.get(nom);
        return p == null ? new Vector3f(0, hauteur / 2, 0) : p;
    }

    /** Transformation de chaque pièce pour cette pose, dans le repère du modèle (pied du Grinch à l'origine). */
    Affine[] poses(Pose p) {
        Matrix4f racine = new Matrix4f().translate(0, p.bond, 0).rotateY((float) Math.toRadians(p.lacet))
                .scale(p.echelle).rotateX((float) Math.toRadians(p.penche)).rotateZ((float) Math.toRadians(p.roulis));
        Matrix4f tete = autour(pivot("cou"), new Matrix4f().rotateY((float) Math.toRadians(p.teteLacet))
                .rotateX((float) Math.toRadians(p.teteTangage)));
        Matrix4f brasD = autour(pivot("epaule-d"), new Matrix4f().rotateX((float) Math.toRadians(p.brasD)));
        Matrix4f brasG = autour(pivot("epaule-g"), new Matrix4f().rotateX((float) Math.toRadians(p.brasG)));
        Matrix4f jambeD = autour(pivot("hanche-d"), new Matrix4f().rotateX((float) Math.toRadians(p.jambeD)));
        Matrix4f jambeG = autour(pivot("hanche-g"), new Matrix4f().rotateX((float) Math.toRadians(p.jambeG)));
        Affine[] out = new Affine[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            Matrix4f m = new Matrix4f(racine);
            String g = groupes[i];
            switch (g) {
                case "tete" -> m.mul(tete);
                case "bras-d" -> m.mul(brasD);
                case "bras-g" -> m.mul(brasG);
                case "jambe-d" -> m.mul(jambeD);
                case "jambe-g" -> m.mul(jambeG);
                default -> {
                }
            }
            if (g.startsWith("carotte-")) {
                int n = g.charAt(g.length() - 1) - '0';
                if (n > p.carottes) {
                    m.mul(new Matrix4f().translate(centres[i]).scale(0.001f).translate(-centres[i].x, -centres[i].y, -centres[i].z));
                }
            }
            m.mul(pieces[i].matrice());
            out[i] = Affine.of(m);
        }
        return out;
    }

    private static Matrix4f autour(Vector3f pivot, Matrix4f rotation) {
        return new Matrix4f().translate(pivot).mul(rotation).translate(-pivot.x, -pivot.y, -pivot.z);
    }

    /** Une boîte de taille (sx, sy, sz) centrée en (cx, cy, cz), tournée autour de son centre (degrés, X puis Y puis Z). */
    private static void boite(List<Piece> p, String groupe, Material m, float cx, float cy, float cz,
                              float sx, float sy, float sz, float rx, float ry, float rz) {
        Matrix4f mat = new Matrix4f().translate(cx, cy, cz)
                .rotateY((float) Math.toRadians(ry)).rotateX((float) Math.toRadians(rx)).rotateZ((float) Math.toRadians(rz))
                .scale(sx, sy, sz).translate(-0.5f, -0.5f, -0.5f);
        p.add(Piece.bloc(Bukkit.createBlockData(m), mat, groupe));
    }
}
