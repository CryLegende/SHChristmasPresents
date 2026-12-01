package org.Cry_Legende.sHChristmasPresents.clicker;

import net.kyori.adventure.text.Component;
import org.Cry_Legende.sHChristmasPresents.rendu.Affine;
import org.Cry_Legende.sHChristmasPresents.rendu.Objet3D;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Un bonhomme de neige du clicker montré par paquets. Au repos, il regarde autour de lui et balance les bras ; quand on
 * le clique, sa tête suit le dernier joueur, il s'agite si on clique vite, et il s'endort (yeux fermés, petit « z »)
 * quand personne ne vient. Pendant la tempête, il lève les bras et la neige s'accumule sur lui, puis il se secoue.
 * Au clic, celui qui clique le voit s'écraser à chaque fois ; les autres joueurs proches le voient sauter au plus une fois
 * toutes les quelques ticks, et les joueurs loin ne reçoivent rien. Fil principal.
 */
final class Bonhomme extends Objet3D {

    /** Ce que le clicker reçoit d'un bonhomme. */
    interface Ecoute {
        void clic(Bonhomme bonhomme, Player joueur);

        /** Le bonhomme vient d'être envoyé à ce joueur (le contour de son écharpe ×2, s'il l'a pour lui). */
        void montre(Bonhomme bonhomme, Player joueur);
    }

    /** Réglages du comportement (config.yml, clicker.vivant et clicker.saut). */
    record Reglages(double distanceRegard, float angleMax, int sommeilTicks, int agiteParSeconde, double distanceAutres,
                    int intervalleAutres, Component z) {
        static final Reglages DEFAUT = new Reglages(8, 60, 1200, 8, 24, 30, Component.text("z"));
    }

    private static final int SECOUSSE = 24;
    private static final int CYCLE_Z = 40;
    private static final float TOLERANCE = 0.002f;

    private final ModeleBonhomme modele;
    private final Ecoute ecoute;
    final float lacet;
    private final int decalage;
    private final Map<String, Affine[]> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Affine[]> e) {
            return size() > 96;
        }
    };
    private final Affine[] envoyees;
    private final Map<UUID, Long> sauts = new HashMap<>();
    private final ArrayDeque<Long> clicsRecents = new ArrayDeque<>();
    private final int zId;
    private Reglages reglages = Reglages.DEFAUT;

    private boolean tempete;
    private float neige;
    private float nez = 1;
    private long secousseA = Long.MIN_VALUE / 2;
    private long dernierClic;
    private boolean dort;
    /** Poses de la tête déjà envoyées à chaque joueur (chacun voit le bonhomme le regarder, lui). */
    private final Map<UUID, Affine[]> teteVue = new HashMap<>();
    private ModeleBonhomme.Pose courante = new ModeleBonhomme.Pose();

    Bonhomme(World monde, double x, double y, double z, float lacet, float echelle, int portee, ModeleBonhomme modele,
             Ecoute ecoute) {
        super(monde, x, y, z, lacet, echelle, modele.pieces, ModeleBonhomme.LARGEUR * echelle,
                ModeleBonhomme.HAUTEUR * echelle, portee);
        this.lacet = lacet;
        this.modele = modele;
        this.ecoute = ecoute;
        this.decalage = ThreadLocalRandom.current().nextInt(ModeleBonhomme.IMAGES_REPOS * ModeleBonhomme.PAS);
        this.envoyees = new Affine[modele.pieces.length];
        this.zId = nouvelExtra();
        // Pose de départ (neige cachée, carotte en place), avant que quiconque ne le voie
        Affine[] depart = placees(ModeleBonhomme.repos(courante, 0, 9));
        for (int i = 0; i < depart.length; i++) {
            poser(i, depart[i], 0);
            envoyees[i] = depart[i];
        }
    }

    void regler(Reglages r) {
        this.reglages = r;
    }

    // ---- état partagé, piloté par le clicker, la tempête et le Grinch

    void tempete(boolean active) {
        tempete = active;
    }

    /** Neige accumulée, de 0 (rien) à 1 (couche entière). */
    void neige(float niveau) {
        neige = Math.max(0, Math.min(1, niveau));
    }

    float neige() {
        return neige;
    }

    /** Carotte en place (vrai) ou volée. */
    void nez(boolean present) {
        nez = present ? 1 : 0;
    }

    boolean aSonNez() {
        return nez > 0;
    }

    /** Se secoue (fin de tempête). */
    void secouer() {
        secousseA = tick();
    }

    /** Contour de l'écharpe chez ce joueur (écharpe ×2 pour lui). */
    void lueurEcharpe(Player joueur, boolean active, int couleur) {
        for (int i : modele.echarpe) {
            lueurPour(joueur, i, active, couleur);
        }
    }

    Location position() {
        return new Location(monde, x, y, z, lacet, 0);
    }

    Location tete() {
        return new Location(monde, x, y + 1.65 * echelle(), z);
    }

    Location chapeau() {
        return new Location(monde, x, y + 2.3 * echelle(), z);
    }

    boolean dort() {
        return dort;
    }

    // ---- clics

    @Override
    protected void clic(Player joueur, boolean gauche) {
        ecoute.clic(this, joueur);
    }

    @Override
    protected void apresMontrer(Player joueur) {
        if (dort) {
            montrerTexte(joueur, zId, reglages.z(), poseZ(0));
            poserExtra(joueur, zId, poseZ(1), CYCLE_Z - 4);
        }
        ecoute.montre(this, joueur);
    }

    /** Un clic a compté : le bonhomme se réveille s'il dormait et saute. */
    void clique(Player joueur) {
        long t = tick();
        dernierClic = t;
        clicsRecents.addLast(t);
        while (!clicsRecents.isEmpty() && t - clicsRecents.peekFirst() > 20) {
            clicsRecents.pollFirst();
        }
        if (dort) {
            reveiller();
        }
        sauter(joueur, t);
    }

    private void sauter(Player cliqueur, long t) {
        double d2max = reglages.distanceAutres() * reglages.distanceAutres();
        for (Player v : List.copyOf(spectateurs())) {
            UUID u = v.getUniqueId();
            Long dernier = sauts.get(u);
            // Chacun voit le saut avec la tête tournée vers lui
            ModeleBonhomme.Pose base = vue(v, courante);
            if (u.equals(cliqueur.getUniqueId())) {
                if (dernier != null && t - dernier < 4) {
                    continue;
                }
                sauts.put(u, t);
                jouerPour(v, List.of(new Image(0, placees(ModeleBonhomme.ecrase(base)), 2),
                        new Image(2, placees(ModeleBonhomme.etire(base)), 3)), 4);
                continue;
            }
            if (dernier != null && t - dernier < reglages.intervalleAutres()) {
                continue;
            }
            Location l = v.getLocation();
            double dx = l.getX() - x, dy = l.getY() - y, dz = l.getZ() - z;
            if (dx * dx + dy * dy + dz * dz > d2max) {
                continue;
            }
            sauts.put(u, t);
            jouerPour(v, List.of(new Image(0, placees(ModeleBonhomme.ecrase(base)), 2)), 4);
        }
    }

    /** La fête d'un niveau, pour ce seul joueur : élan, saut bras levés, un tour sur lui-même, atterrissage et rebond. */
    void danserPour(Player joueur) {
        ModeleBonhomme.Pose b = courante.copie();
        b.teteLacet = 0;
        b.teteTangage = 0;
        List<Image> images = new ArrayList<>();
        ModeleBonhomme.Pose elan = b.copie();
        elan.corps.mul(1.06f, 0.9f, 1.06f);
        elan.brasG += 20;
        elan.brasD -= 20;
        images.add(new Image(0, placees(elan), 3));
        ModeleBonhomme.Pose saut = b.copie();
        saut.corps.mul(0.95f, 1.1f, 0.95f);
        saut.hauteur = 0.35f;
        saut.brasG -= 60;
        saut.brasD += 60;
        images.add(new Image(3, placees(saut), 4));
        // Le tour en 8 pas de 45° : au-delà, le client couperait les coins entre deux images
        for (int k = 1; k <= 8; k++) {
            ModeleBonhomme.Pose tour = saut.copie();
            tour.tour = 45 * k;
            tour.hauteur = 0.35f + (float) (0.12 * Math.sin(Math.PI * k / 8));
            images.add(new Image(5 + 2 * k, placees(tour), 2));
        }
        ModeleBonhomme.Pose atterrit = b.copie();
        atterrit.corps.mul(1.08f, 0.86f, 1.08f);
        atterrit.brasG -= 30;
        atterrit.brasD += 30;
        images.add(new Image(21, placees(atterrit), 3));
        ModeleBonhomme.Pose rebond = b.copie();
        rebond.corps.mul(0.98f, 1.04f, 0.98f);
        rebond.brasG -= 10;
        rebond.brasD += 10;
        images.add(new Image(24, placees(rebond), 3));
        jouerPour(joueur, images, 4);
        sauts.put(joueur.getUniqueId(), tick() + 26);
    }

    // ---- animation commune

    @Override
    protected void animer(long tick) {
        boolean doitDormir = !tempete && tick - dernierClic > reglages.sommeilTicks() && tick - secousseA > SECOUSSE;
        if (doitDormir && !dort) {
            endormir();
        }
        if (dort && (tick + decalage) % CYCLE_Z == 0) {
            for (Player p : spectateurs()) {
                poserExtra(p, zId, poseZ(0), 0);
            }
        } else if (dort && (tick + decalage) % CYCLE_Z == 1) {
            for (Player p : spectateurs()) {
                poserExtra(p, zId, poseZ(1), CYCLE_Z - 4);
            }
        }
        long s = tick - secousseA;
        if (s >= 0 && s < SECOUSSE) {
            if (s % 2 == 0) {
                ModeleBonhomme.Pose p = courante.copie();
                float ampleur = 12f * (1 - s / (float) SECOUSSE);
                p.corpsLacet = (s / 2) % 2 == 0 ? ampleur : -ampleur;
                p.brasG -= 20;
                p.brasD += 20;
                envoyer(p, 2);
            }
            return;
        }
        boolean agite = !clicsRecents.isEmpty() && tick - clicsRecents.peekLast() <= 20
                && clicsRecents.size() >= reglages.agiteParSeconde();
        int pas = agite ? 5 : tempete ? 8 : ModeleBonhomme.PAS;
        if ((tick + decalage) % pas != 0 && s != SECOUSSE) {
            return;
        }
        int f = (int) (((tick + decalage) / pas) % ModeleBonhomme.IMAGES_REPOS);
        courante = poseCourante(f, tick);
        envoyer(courante, pas);
    }

    private ModeleBonhomme.Pose poseCourante(int f, long tick) {
        ModeleBonhomme.Pose base = new ModeleBonhomme.Pose();
        base.nez = nez;
        base.neige = neige;
        if (dort) {
            base.yeux = 0.12f;
            base.teteTangage = 14;
            base.teteRoulis = 6;
            base.brasG = 18;
            base.brasD = -18;
            return ModeleBonhomme.repos(base, f, 2);
        }
        if (tempete) {
            base.brasG = -40;
            base.brasD = 40;
            base.teteTangage = -6;
            return ModeleBonhomme.repos(base, f, 6);
        }
        return ModeleBonhomme.repos(base, f, 9);
    }

    /**
     * La pose vue par ce joueur : la tête tournée vers lui s'il est assez près et que le bonhomme est réveillé (sans
     * balancement, pour rien renvoyer tant qu'il ne bouge pas), sinon la pose commune qui regarde autour.
     */
    private ModeleBonhomme.Pose vue(Player v, ModeleBonhomme.Pose commune) {
        if (dort || reglages.angleMax() <= 0) {
            return commune;
        }
        Location l = v.getLocation();
        double dx = l.getX() - x, dz = l.getZ() - z;
        double r = reglages.distanceRegard();
        if (dx * dx + dz * dz > r * r) {
            return commune;
        }
        ModeleBonhomme.Pose p = commune.copie();
        p.teteLacet = angleVers(l);
        p.teteRoulis = 0;
        return p;
    }

    /**
     * Envoie ce qui a changé : le corps et les bras, les mêmes pour tous ; la tête, joueur par joueur (chacun voit le
     * bonhomme le regarder, lui), sauf pendant l'animation privée d'un joueur.
     */
    private void envoyer(ModeleBonhomme.Pose p, int ticks) {
        Affine[] a = placees(p);
        for (int i = 0; i < a.length; i++) {
            if (modele.tete[i]) {
                poserSansEnvoi(i, a[i]);
            } else if (envoyees[i] == null || !envoyees[i].near(a[i], TOLERANCE)) {
                poser(i, a[i], ticks);
                envoyees[i] = a[i];
            }
        }
        for (Player v : spectateurs()) {
            UUID u = v.getUniqueId();
            if (enPrive(u)) {
                continue;
            }
            Affine[] cible = placees(vue(v, p));
            Affine[] deja = teteVue.get(u);
            for (int i = 0; i < cible.length; i++) {
                if (modele.tete[i] && (deja == null || !deja[i].near(cible[i], TOLERANCE))) {
                    poserPour(v, i, cible[i], ticks);
                }
            }
            teteVue.put(u, cible);
        }
        if (tick() % 200 < ticks && teteVue.size() > spectateurs().size()) {
            java.util.Set<UUID> ici = new java.util.HashSet<>();
            for (Player v : spectateurs()) {
                ici.add(v.getUniqueId());
            }
            teteVue.keySet().retainAll(ici);
        }
    }

    @Override
    protected Affine poseArrivee(Player joueur, int piece) {
        if (!modele.tete[piece]) {
            return super.poseArrivee(joueur, piece);
        }
        Affine[] a = placees(vue(joueur, courante));
        teteVue.put(joueur.getUniqueId(), a);
        return a[piece];
    }

    @Override
    protected Affine poseFinPrivee(Player joueur, int piece) {
        if (!modele.tete[piece]) {
            return super.poseFinPrivee(joueur, piece);
        }
        Affine[] a = placees(vue(joueur, courante));
        teteVue.put(joueur.getUniqueId(), a);
        return a[piece];
    }

    /** Poses de la pose donnée, placées dans le repère de l'entité (en cache : les mêmes poses reviennent sans cesse). */
    private Affine[] placees(ModeleBonhomme.Pose p) {
        return cache.computeIfAbsent(p.cle(), k -> {
            Affine[] m = modele.poses(p);
            Affine[] out = new Affine[m.length];
            for (int i = 0; i < m.length; i++) {
                out[i] = placer(m[i]);
            }
            return out;
        });
    }

    /** Lacet de tête (degrés, repère du modèle) pour regarder ce lieu, borné à angleMax. */
    private float angleVers(Location l) {
        double dx = l.getX() - x, dz = l.getZ() - z;
        if (dx * dx + dz * dz < 0.01) {
            return 0;
        }
        double monde = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = lacet - monde;
        rel = ((rel + 540) % 360) - 180;
        float max = reglages.angleMax();
        return (float) (Math.round(Math.max(-max, Math.min(max, rel)) / 10.0) * 10);
    }

    private void endormir() {
        dort = true;
        for (Player p : spectateurs()) {
            montrerTexte(p, zId, reglages.z(), poseZ(0));
            poserExtra(p, zId, poseZ(1), CYCLE_Z - 4);
        }
    }

    private void reveiller() {
        dort = false;
        for (Player p : spectateurs()) {
            retirerExtra(p, zId);
        }
    }

    /** Le petit « z » : en bas et petit (0), en haut et plus grand (1), un peu à côté du chapeau. */
    private Affine poseZ(int haut) {
        float e = echelle();
        float h = (haut == 0 ? 2.35f : 2.95f) * e;
        float taille = (haut == 0 ? 0.6f : 1.1f) * e;
        Vector3f decal = new Quaternionf(orientation()).transform(new Vector3f(0.28f * e, h, 0));
        return new Affine(decal, new Quaternionf(), new Vector3f(taille, taille, taille), new Quaternionf());
    }
}
