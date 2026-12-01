package org.Cry_Legende.sHChristmasPresents.rendu;

import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Un modèle posé dans un monde et montré par paquets aux joueurs proches (voir {@link Scene}). Chaque pièce garde sa
 * pose courante, la même pour tous (repère de l'entité : pied du modèle, orientation et échelle déjà appliquées) ; une
 * sous-classe anime en appelant {@link #poser(int, Affine, int)} et répond aux clics sur sa zone. Un joueur peut aussi
 * voir une animation à lui seul ({@link #jouerPour}) : pendant ce temps, les poses communes ne lui sont pas envoyées, il
 * les retrouve à la fin. Fil principal uniquement.
 */
public abstract class Objet3D {

    private static final Vector3f ZERO = new Vector3f();

    /** Une image d'une animation privée : poses (null = pièce inchangée) atteintes en duree ticks, apres ticks après le début. */
    public record Image(int apres, Affine[] poses, int duree) {
    }

    private static final class Privee {
        final List<Image> images;
        final long debut;
        final int retour;
        final long fin;
        int suivante;

        Privee(List<Image> images, long debut, int retour) {
            this.images = images;
            this.debut = debut;
            this.retour = retour;
            long f = debut;
            for (Image i : images) {
                f = Math.max(f, debut + i.apres() + i.duree());
            }
            this.fin = f;
        }
    }

    protected final World monde;
    protected final double x;
    protected final double y;
    protected final double z;
    private final Quaternionf orientation;
    private final float echelle;
    protected final Piece[] pieces;
    private final int[] ids;
    private final int zoneId;
    private final float zoneLargeur;
    private final float zoneHauteur;
    private double zoneX;
    private double zoneY;
    private double zoneZ;
    private final Affine[] poses;
    private final Map<UUID, Player> spectateurs = new HashMap<>();
    private final Map<UUID, Privee> privees = new HashMap<>();
    private final List<Integer> extras = new ArrayList<>();
    private final int portee;
    private long tick;

    /**
     * @param lacet       lacet Minecraft en degrés (0 = le devant du modèle, +z, regarde le sud)
     * @param zoneLargeur 0 = pas de zone de clic
     */
    protected Objet3D(World monde, double x, double y, double z, float lacet, float echelle, Piece[] pieces,
                      float zoneLargeur, float zoneHauteur, int portee) {
        this.monde = monde;
        this.x = x;
        this.y = y;
        this.z = z;
        this.orientation = new Quaternionf().rotationY((float) Math.toRadians(-lacet));
        this.echelle = echelle;
        this.pieces = pieces;
        this.ids = new int[pieces.length];
        this.poses = new Affine[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            ids[i] = Paquets.nouvelId();
            poses[i] = placer(Affine.of(pieces[i].matrice()));
        }
        this.zoneLargeur = zoneLargeur;
        this.zoneHauteur = zoneHauteur;
        this.zoneId = zoneLargeur > 0 ? Paquets.nouvelId() : -1;
        this.zoneX = x;
        this.zoneY = y;
        this.zoneZ = z;
        this.portee = Math.max(8, portee);
    }

    /** Une pose du repère du modèle placée dans celui de l'entité (orientation et échelle de l'objet). */
    public final Affine placer(Affine modele) {
        return modele.placed(ZERO, orientation, echelle);
    }

    /** Appelé à chaque tick tant qu'au moins un joueur voit l'objet. */
    protected void animer(long tick) {
    }

    /** Clic sur la zone (fil principal). */
    protected void clic(Player joueur, boolean gauche) {
    }

    /** Pose envoyée à un joueur qui arrive (par défaut la pose courante). */
    protected Affine poseArrivee(int piece) {
        return poses[piece];
    }

    /** Pose envoyée à ce joueur quand il arrive (par défaut la pose d'arrivée commune). */
    protected Affine poseArrivee(Player joueur, int piece) {
        return poseArrivee(piece);
    }

    /** Pose que ce joueur retrouve à la fin de son animation privée (par défaut la pose commune). */
    protected Affine poseFinPrivee(Player joueur, int piece) {
        return poses[piece];
    }

    /** Change la pose commune d'une pièce sans l'envoyer (la sous-classe l'envoie elle-même, joueur par joueur). */
    protected final void poserSansEnvoi(int piece, Affine pose) {
        poses[piece] = pose;
    }

    /** Vrai si ce joueur peut voir l'objet (un objet à un seul joueur répond faux aux autres). */
    protected boolean visiblePour(Player joueur) {
        return true;
    }

    /** Juste après l'envoi de l'objet à un joueur : ce qui ne regarde que lui (contour, texte...). */
    protected void apresMontrer(Player joueur) {
    }

    /** Le tick de la scène en cours. */
    protected final long tick() {
        return tick;
    }

    /** Nouvelle pose d'une pièce, envoyée à tous ceux qui voient l'objet (sauf pendant leur animation privée), atteinte en ticks. */
    protected final void poser(int piece, Affine pose, int ticks) {
        poses[piece] = pose;
        for (Player p : spectateurs.values()) {
            if (!privees.containsKey(p.getUniqueId())) {
                Paquets.poser(p, ids[piece], pose, ticks);
            }
        }
    }

    /** Pose envoyée à ce seul joueur, sans changer la pose commune. */
    protected final void poserPour(Player joueur, int piece, Affine pose, int ticks) {
        if (spectateurs.containsKey(joueur.getUniqueId())) {
            Paquets.poser(joueur, ids[piece], pose, ticks);
        }
    }

    /**
     * Animation vue par ce seul joueur ; à la fin, il retrouve les poses communes en {@code retour} ticks. Une nouvelle
     * animation remplace celle en cours.
     */
    protected final void jouerPour(Player joueur, List<Image> images, int retour) {
        if (!spectateurs.containsKey(joueur.getUniqueId()) || images.isEmpty()) {
            return;
        }
        privees.put(joueur.getUniqueId(), new Privee(List.copyOf(images), tick, Math.max(0, retour)));
        avancerPrivees();
    }

    /** Vrai si ce joueur regarde une animation privée de l'objet. */
    protected final boolean enPrive(UUID uuid) {
        return privees.containsKey(uuid);
    }

    /** Contour lumineux d'une pièce chez ce seul joueur. */
    protected final void lueurPour(Player joueur, int piece, boolean active, int couleur) {
        if (spectateurs.containsKey(joueur.getUniqueId())) {
            Paquets.lueur(joueur, ids[piece], active, couleur);
        }
    }

    /** Déplace la zone de clic chez tous ceux qui voient l'objet (pied de la zone, centré). */
    protected final void deplacerZone(double nx, double ny, double nz) {
        zoneX = nx;
        zoneY = ny;
        zoneZ = nz;
        if (zoneId < 0) {
            return;
        }
        for (Player p : spectateurs.values()) {
            Paquets.deplacer(p, zoneId, nx, ny, nz);
        }
    }

    /** Une entité de plus à cet objet (texte...), retirée avec lui. */
    protected final int nouvelExtra() {
        int id = Paquets.nouvelId();
        extras.add(id);
        return id;
    }

    /** Texte flottant (entité extra) chez ce joueur, posé au pied de l'objet puis placé par la pose. */
    protected final void montrerTexte(Player joueur, int id, Component texte, Affine pose) {
        Paquets.texte(joueur, id, x, y, z, texte, pose, portee / 48f);
    }

    /** Pose d'une entité extra chez ce joueur. */
    protected final void poserExtra(Player joueur, int id, Affine pose, int ticks) {
        Paquets.poser(joueur, id, pose, ticks);
    }

    /** Retire des entités extra chez ce joueur. */
    protected final void retirerExtra(Player joueur, int... id) {
        Paquets.retirer(joueur, id);
    }

    protected final boolean vu() {
        return !spectateurs.isEmpty();
    }

    protected final Collection<Player> spectateurs() {
        return spectateurs.values();
    }

    protected final Affine pose(int piece) {
        return poses[piece];
    }

    final void tic(long t) {
        tick = t;
        if (!privees.isEmpty()) {
            avancerPrivees();
        }
        animer(t);
    }

    private void avancerPrivees() {
        Iterator<Map.Entry<UUID, Privee>> it = privees.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Privee> e = it.next();
            Player p = spectateurs.get(e.getKey());
            Privee a = e.getValue();
            if (p == null) {
                it.remove();
                continue;
            }
            while (a.suivante < a.images.size() && tick >= a.debut + a.images.get(a.suivante).apres()) {
                Image im = a.images.get(a.suivante++);
                for (int i = 0; i < pieces.length && i < im.poses().length; i++) {
                    if (im.poses()[i] != null) {
                        Paquets.poser(p, ids[i], im.poses()[i], im.duree());
                    }
                }
            }
            if (a.suivante >= a.images.size() && tick >= a.fin) {
                it.remove();
                for (int i = 0; i < pieces.length; i++) {
                    Paquets.poser(p, ids[i], poseFinPrivee(p, i), a.retour);
                }
            }
        }
    }

    final void montrer(Player joueur) {
        float vue = portee / 48f;
        for (int i = 0; i < ids.length; i++) {
            Paquets.montrer(joueur, ids[i], x, y, z, pieces[i], poseArrivee(joueur, i), vue);
        }
        if (zoneId >= 0) {
            Paquets.zone(joueur, zoneId, zoneX, zoneY, zoneZ, zoneLargeur, zoneHauteur);
        }
        spectateurs.put(joueur.getUniqueId(), joueur);
        apresMontrer(joueur);
    }

    private int[] tousIds() {
        int[] out = new int[ids.length + (zoneId >= 0 ? 1 : 0) + extras.size()];
        System.arraycopy(ids, 0, out, 0, ids.length);
        int n = ids.length;
        if (zoneId >= 0) {
            out[n++] = zoneId;
        }
        for (int e : extras) {
            out[n++] = e;
        }
        return out;
    }

    final void cacher(Player joueur) {
        privees.remove(joueur.getUniqueId());
        if (spectateurs.remove(joueur.getUniqueId()) != null) {
            Paquets.retirer(joueur, tousIds());
        }
    }

    final void cacherTous() {
        int[] tous = tousIds();
        for (Player p : spectateurs.values()) {
            Paquets.retirer(p, tous);
        }
        spectateurs.clear();
        privees.clear();
    }

    final void oublier(UUID uuid) {
        spectateurs.remove(uuid);
        privees.remove(uuid);
    }

    final boolean voit(UUID uuid) {
        return spectateurs.containsKey(uuid);
    }

    final int zoneId() {
        return zoneId;
    }

    final int portee() {
        return portee;
    }

    public final World monde() {
        return monde;
    }

    public final double x() {
        return x;
    }

    public final double y() {
        return y;
    }

    public final double z() {
        return z;
    }

    public final float echelle() {
        return echelle;
    }

    /** Orientation de l'objet (lacet), pour placer une pose calculée à part. */
    protected final Quaternionf orientation() {
        return new Quaternionf(orientation);
    }
}
