package org.Cry_Legende.sHChristmasPresents.clicker;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.Cry_Legende.sHChristmasPresents.SHChristmasPresents;
import org.Cry_Legende.sHChristmasPresents.commun.Console;
import org.Cry_Legende.sHChristmasPresents.commun.Messages;
import org.Cry_Legende.sHChristmasPresents.commun.Particules;
import org.Cry_Legende.sHChristmasPresents.commun.Son;
import org.Cry_Legende.sHChristmasPresents.commun.Textes;
import org.Cry_Legende.sHChristmasPresents.rendu.Scene;
import org.Cry_Legende.sHChristmasPresents.stockage.Base;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bonhommes de neige clicker (2.4) : chaque clic compte, chaque niveau donne des boules de neige magiques. De temps en temps, l'écharpe
 * d'un bonhomme brille pour un joueur et compte double quelques secondes, la tempête de chaque heure aussi, une boule dorée apparaît de temps en temps
 * à côté du bonhomme cliqué, un cadeau tombe tous les quelques niveaux, et le son monte pendant une série. Clics et
 * niveau par année dans shxmas_clicker (écrits en lot toutes les minutes). Les clics arrivent sur le fil principal
 * (la scène les y renvoie) ; les données d'un joueur restent verrouillées pendant leur mise à jour, les placeholders
 * les lisant d'ailleurs.
 */
public final class Clicker implements Listener, Bonhomme.Ecoute {

    /** Ancien playerdata.yml : clics de Noël 2025, repris une fois dans la base sous cette année. */
    private static final int ANNEE_PLAYERDATA = 2025;
    /** Niveaux gagnés au plus en un clic (les suivants viennent aux clics d'après). */
    private static final int NIVEAUX_PAR_CLIC = 5;

    static final class Donnees {
        volatile int clics;
        volatile int niveau;
        volatile LocalDate jour;
        volatile int clicsJour;
        Location derniere;
        int immobiles;
        int serie;
        long dernierMs;
        int depuisDoree;
        volatile String pseudo;
        LocalDate jourPlace;
        int meilleurePlace;
        long classementVuMs;
    }

    /** Un gain de la boule dorée : poids, clics comptés et boules gagnés, titre (« », super, jackpot). */
    record Gain(double poids, int clics, int boules, String titre) {
    }

    record Reglages(int maxCps, int immobiles, double distanceMin,
                    double niveau1, double multiplicateur, int maxParNiveau, int bascule,
                    int boulesBase, int boulesParNiveau, int boulesMax, boolean chatChaqueNiveau,
                    int boulesVolantes, boolean danse,
                    int palierDepuis, int palierPas, List<List<String>> palierCommandes,
                    long seriePauseMs, String gamme, int clicsParNote, float hauteurDepart, int[] notes,
                    Son cloche, float clocheDepart,
                    boolean echarpeActif, int multEcharpe, int echarpeDuree, int echarpeMin, int echarpeMax,
                    int echarpeInactif, int couleurEcharpe, Son sonEcharpe, Particules particulesEcharpe,
                    boolean doreeActif, int doreeChance, int doreeGarantie, int doreeDuree, double doreeDistMin,
                    double doreeDistMax, double doreeHautMin, double doreeHautMax, float doreeTaille, int doreeCouleur,
                    List<Gain> gains, Son sonDoree, Son sonAttrape, Particules particulesAttrape,
                    int places, Son sonVolee) {
    }

    /** L'écharpe ×2 d'un joueur : index du bonhomme (-1 hors bonus), fin du bonus, prochain bonus, dernier clic. */
    private static final class Echarpe {
        int index = -1;
        long fin;
        long prochaine;
        long dernierClic;
    }

    record Place(UUID uuid, String pseudo, int clics) {
    }

    private final SHChristmasPresents plugin;
    private final Base base;
    private final int annee;
    private final NamespacedKey cle;
    private final Map<UUID, Donnees> donnees = new ConcurrentHashMap<>();
    private final Set<UUID> modifies = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> derniersClics = new ConcurrentHashMap<>();
    private final Scene scene;
    private final ModeleBonhomme modele = new ModeleBonhomme();
    private final List<Bonhomme> bonhommes = new ArrayList<>();
    private final File fichierBonhommes;
    private final Tempete tempete;
    private final ChasseGrinch grinch;
    private final Map<UUID, Echarpe> echarpes = new HashMap<>();
    private final Map<UUID, BouleDoree> dorees = new HashMap<>();
    private final List<BouleDoree> departs = new ArrayList<>();
    private final List<BouleVolante> volantes = new ArrayList<>();
    private volatile List<Place> top = List.of();
    private long topCalculeMs;
    private BukkitTask ecriture;
    private BukkitTask tache;
    private volatile Son sonClic;
    private volatile Particules particules = Particules.AUCUNE;
    private volatile String barre;
    private volatile String niveauTexte;
    private volatile String antiAfk;
    private volatile Reglages reglages;
    private volatile Bonhomme.Reglages reglagesBonhommes = Bonhomme.Reglages.DEFAUT;

    public Clicker(SHChristmasPresents plugin, Base base, int annee, Scene scene) {
        this.plugin = plugin;
        this.base = base;
        this.annee = annee;
        this.scene = scene;
        this.cle = new NamespacedKey(plugin, "clicker_snowman");
        this.fichierBonhommes = new File(plugin.getDataFolder(), "bonhommes.yml");
        this.tempete = new Tempete(plugin, scene, bonhommes, this::apresTempete);
        this.grinch = new ChasseGrinch(plugin, scene, bonhommes, this, tempete);
    }

    // ---- réglages

    public void configurer() {
        FileConfiguration c = plugin.getConfig();
        java.util.logging.Logger log = plugin.getLogger();
        sonClic = Son.lire(c.getString("clicker.son", "BLOCK_SNOW_BREAK 0.5 1.5"), 0.5f, 1.5f);
        particules = Particules.lire(c.getStringList("clicker.particules"), log, "config.yml, clicker.particules");
        barre = plugin.messages().brut("clicker.barre");
        niveauTexte = plugin.messages().brut("clicker.niveau");
        antiAfk = plugin.messages().brut("clicker.anti-afk");
        double niveau1 = c.getDouble("clicker.clics-niveau-1", 50);
        double mult = c.getDouble("clicker.multiplicateur-clics", 1.5);
        int maxParNiveau = Math.max(0, c.getInt("clicker.clics-max-par-niveau", 0));
        List<List<String>> palierCommandes = new ArrayList<>();
        for (Object o : c.getList("clicker.paliers.recompenses", List.of())) {
            if (o instanceof List<?> l) {
                List<String> cmds = new ArrayList<>();
                for (Object x : l) {
                    cmds.add(String.valueOf(x));
                }
                palierCommandes.add(List.copyOf(cmds));
            } else if (o != null) {
                palierCommandes.add(List.of(String.valueOf(o)));
            }
        }
        List<Gain> gains = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("clicker.boule-doree.gains")) {
            double poids = nombre(m.get("poids"), 0);
            if (poids > 0) {
                gains.add(new Gain(poids, (int) nombre(m.get("clics"), 0), (int) nombre(m.get("boules"), 0),
                        m.get("titre") == null ? "" : String.valueOf(m.get("titre")).trim().toLowerCase(Locale.ROOT)));
            }
        }
        int[] notes = c.getIntegerList("clicker.gamme.notes").stream().mapToInt(Integer::intValue).toArray();
        reglages = new Reglages(
                c.getInt("clicker.max-cps", 6),
                c.getInt("clicker.anti-afk.clics-immobiles", 100),
                c.getDouble("clicker.anti-afk.distance-min", 0.4),
                niveau1, mult, maxParNiveau, bascule(niveau1, mult, maxParNiveau),
                c.getInt("clicker.boules-base", 1), c.getInt("clicker.boules-par-niveau", 1),
                c.getInt("clicker.boules-max", 192), c.getBoolean("clicker.chat-chaque-niveau", true),
                Math.max(0, c.getInt("clicker.fete.boules-volantes", 6)), c.getBoolean("clicker.fete.danse", true),
                c.getInt("clicker.paliers.depuis", 25), Math.max(0, c.getInt("clicker.paliers.tous-les", 5)),
                List.copyOf(palierCommandes),
                Math.round(c.getDouble("clicker.serie.pause-max-secondes", 1.5) * 1000),
                c.getString("clicker.gamme.mode", "neige").trim().toLowerCase(Locale.ROOT),
                Math.max(1, c.getInt("clicker.gamme.clics-par-note", 4)),
                (float) c.getDouble("clicker.gamme.hauteur-depart", 0.8),
                notes.length == 0 ? new int[]{0} : notes,
                Son.lire(c.getString("clicker.gamme.cloche", "BLOCK_NOTE_BLOCK_CHIME 0.3"), 0.3f, 1f),
                (float) c.getDouble("clicker.gamme.cloche-hauteur-depart", 0.5),
                c.getBoolean("clicker.echarpe.actif", true),
                Math.max(1, c.getInt("clicker.echarpe.multiplicateur", 2)),
                Math.max(3, c.getInt("clicker.echarpe.duree-secondes", 20)),
                Math.max(10, c.getInt("clicker.echarpe.intervalle-min-secondes", 90)),
                Math.max(10, c.getInt("clicker.echarpe.intervalle-max-secondes", 180)),
                Math.max(10, c.getInt("clicker.echarpe.inactif-secondes", 120)),
                couleur(c.getString("clicker.echarpe.couleur"), 0xFFC400),
                Son.lire(c.getString("clicker.echarpe.son-debut", "BLOCK_NOTE_BLOCK_BELL 1 1.4")),
                Particules.lire(c.getStringList("clicker.echarpe.particules"), log, "config.yml, clicker.echarpe.particules"),
                c.getBoolean("clicker.boule-doree.actif", true),
                c.getInt("clicker.boule-doree.chance", 400),
                c.getInt("clicker.boule-doree.garantie-clics", 700),
                (int) Math.round(Math.max(1, c.getDouble("clicker.boule-doree.duree-secondes", 3)) * 20),
                c.getDouble("clicker.boule-doree.distance-min", 0.9), c.getDouble("clicker.boule-doree.distance-max", 1.4),
                c.getDouble("clicker.boule-doree.hauteur-min", 0.9), c.getDouble("clicker.boule-doree.hauteur-max", 1.9),
                (float) c.getDouble("clicker.boule-doree.taille", 0.32),
                couleur(c.getString("clicker.boule-doree.couleur"), 0xFFAA00),
                List.copyOf(gains),
                Son.lire(c.getString("clicker.boule-doree.son-apparition", "BLOCK_AMETHYST_BLOCK_CHIME 1 1.6")),
                Son.lire(c.getString("clicker.boule-doree.son-attrape", "ENTITY_EXPERIENCE_ORB_PICKUP 0.8 1.2")),
                Particules.lire(c.getStringList("clicker.boule-doree.particules-attrape"), log, "config.yml, clicker.boule-doree.particules-attrape"),
                Math.max(1, c.getInt("clicker.classement.places", 3)),
                Son.lire(c.getString("clicker.fete.son-boule", "ENTITY_ITEM_PICKUP 0.4 1.6")));
        Messages m = plugin.messages();
        reglagesBonhommes = new Bonhomme.Reglages(
                Math.max(0, c.getDouble("clicker.vivant.distance-regard", 8)),
                (float) c.getDouble("clicker.vivant.angle-max", 60),
                Math.max(200, (int) Math.round(c.getDouble("clicker.vivant.sommeil-secondes", 60) * 20)),
                Math.max(1, c.getInt("clicker.vivant.agite-clics-par-seconde", 8)),
                c.getDouble("clicker.saut.distance-autres", 24),
                Math.max(4, c.getInt("clicker.saut.intervalle-autres-ticks", 30)),
                Messages.legacy(m.brut("clicker.vivant.z")));
        for (Bonhomme b : bonhommes) {
            b.regler(reglagesBonhommes);
        }
        tempete.configurer(c.getConfigurationSection("tempete"));
        grinch.configurer(c.getConfigurationSection("grinch"));
    }

    private static double nombre(Object o, double defaut) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return o == null ? defaut : Double.parseDouble(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return defaut;
        }
    }

    private static int couleur(String texte, int defaut) {
        if (texte == null) {
            return defaut;
        }
        String t = texte.trim().replace("#", "");
        try {
            return Integer.parseInt(t, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return defaut;
        }
    }

    // ---- données

    public void charger(Connection connexion) throws SQLException {
        try (PreparedStatement r = connexion.prepareStatement("SELECT uuid, clics, niveau, jour, clics_jour FROM shxmas_clicker WHERE annee = ?")) {
            r.setInt(1, annee);
            try (ResultSet l = r.executeQuery()) {
                while (l.next()) {
                    Donnees d = new Donnees();
                    d.clics = l.getInt(2);
                    d.niveau = l.getInt(3);
                    java.sql.Date jour = l.getDate(4);
                    d.jour = jour == null ? null : jour.toLocalDate();
                    d.clicsJour = l.getInt(5);
                    donnees.put(UUID.fromString(l.getString(1)), d);
                }
            }
        }
    }

    /**
     * Démarrage : bonhommes de bonhommes.yml (montrés par paquets), écriture toutes les minutes, reprise unique de
     * playerdata.yml, tâche de chaque tick (tempête, écharpe ×2, boules dorées et boules qui volent). Les vrais
     * bonhommes de neige des versions 1.x à 2.0 (snowmen.yml) sont remplacés à leur chargement : leur place passe dans
     * bonhommes.yml, l'entité est retirée et son chunk n'est plus gardé chargé.
     */
    public void demarrer() {
        bonhommes.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fichierBonhommes);
        for (String ligne : yaml.getStringList("bonhommes")) {
            Location l = lirePlace(ligne);
            if (l != null) {
                ajouter(l);
            } else {
                plugin.getLogger().warning("bonhommes.yml : ligne ignorée (monde absent ou ligne invalide) : " + ligne);
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (org.bukkit.World monde : Bukkit.getWorlds()) {
                remplacerAnciens(monde.getEntities());
            }
        });
        if (ecriture == null) {
            ecriture = Bukkit.getScheduler().runTaskTimer(plugin, this::ecrire, 1200L, 1200L);
        }
        if (tache == null) {
            tache = Bukkit.getScheduler().runTaskTimer(plugin, this::tic, 1L, 1L);
        }
        reprendreAncienFichier();
    }

    private Location lirePlace(String ligne) {
        String[] p = ligne.trim().split("\\s+");
        if (p.length < 4) {
            return null;
        }
        org.bukkit.World monde = Bukkit.getWorld(p[0]);
        if (monde == null) {
            return null;
        }
        try {
            return new Location(monde, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    p.length > 4 ? Float.parseFloat(p[4]) : 0f, 0f);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void ajouter(Location l) {
        float echelle = (float) plugin.getConfig().getDouble("clicker.echelle", 1.0);
        int portee = plugin.getConfig().getInt("clicker.portee", 64);
        Bonhomme b = new Bonhomme(l.getWorld(), l.getX(), l.getY(), l.getZ(), l.getYaw(), echelle, portee, modele, this);
        b.regler(reglagesBonhommes);
        bonhommes.add(b);
        scene.ajouter(b);
    }

    /** Anciens bonhommes (vraies entités) : leur place est reprise, l'entité retirée (fil principal). */
    private void remplacerAnciens(java.util.Collection<? extends Entity> entites) {
        boolean change = false;
        for (Entity e : entites) {
            if (!e.getPersistentDataContainer().has(cle, PersistentDataType.BYTE)) {
                continue;
            }
            Location l = e.getLocation();
            boolean connu = false;
            for (Bonhomme b : bonhommes) {
                if (b.monde().equals(l.getWorld()) && b.position().distanceSquared(l) < 0.25) {
                    connu = true;
                    break;
                }
            }
            if (!connu) {
                ajouter(new Location(l.getWorld(), Math.round(l.getX() * 100) / 100.0, l.getY(), Math.round(l.getZ() * 100) / 100.0,
                        Math.round(l.getYaw()), 0));
                change = true;
            }
            l.getChunk().setForceLoaded(false);
            e.remove();
            plugin.getLogger().info("Bonhomme de neige " + (connu ? "en double retiré" : "remplacé par le modèle animé")
                    + " en " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
        }
        if (change) {
            sauverBonhommes();
        }
    }

    @EventHandler
    public void onChargement(EntitiesLoadEvent event) {
        boolean ancien = false;
        for (Entity e : event.getEntities()) {
            if (e.getPersistentDataContainer().has(cle, PersistentDataType.BYTE)) {
                ancien = true;
                break;
            }
        }
        if (ancien) {
            List<Entity> entites = List.copyOf(event.getEntities());
            plugin.sync(() -> remplacerAnciens(entites));
        }
    }

    private void reprendreAncienFichier() {
        File ancien = new File(plugin.getDataFolder(), "playerdata.yml");
        String marque = "clicker-repris-" + ANNEE_PLAYERDATA;
        if (!ancien.exists() || plugin.etat().globale(marque) != null) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(ancien);
        Map<String, int[]> lignes = new HashMap<>();
        for (String uuid : yaml.getKeys(false)) {
            int clics = yaml.getInt(uuid + ".clicks", 0);
            if (clics > 0) {
                lignes.put(uuid, new int[]{clics, yaml.getInt(uuid + ".level", 0)});
            }
        }
        plugin.etat().setGlobale(marque, Integer.toString(lignes.size()));
        base.ecrire("reprise playerdata.yml", c -> {
            try (PreparedStatement r = c.prepareStatement("INSERT IGNORE INTO shxmas_clicker (annee, uuid, clics, niveau) VALUES (?, ?, ?, ?)")) {
                for (Map.Entry<String, int[]> e : lignes.entrySet()) {
                    r.setInt(1, ANNEE_PLAYERDATA);
                    r.setString(2, e.getKey());
                    r.setInt(3, e.getValue()[0]);
                    r.setInt(4, e.getValue()[1]);
                    r.addBatch();
                }
                r.executeBatch();
            }
        });
        plugin.getLogger().info("playerdata.yml repris dans la base : " + lignes.size() + " joueurs du clicker " + ANNEE_PLAYERDATA);
    }

    /** Écrit les joueurs modifiés (fil principal → file de la base). */
    public void ecrire() {
        if (modifies.isEmpty()) {
            return;
        }
        List<Object[]> lot = new ArrayList<>();
        for (UUID uuid : List.copyOf(modifies)) {
            modifies.remove(uuid);
            Donnees d = donnees.get(uuid);
            if (d != null) {
                lot.add(new Object[]{uuid.toString(), d.clics, d.niveau, d.jour, d.clicsJour});
            }
        }
        base.ecrire("clicker", c -> {
            try (PreparedStatement r = c.prepareStatement("INSERT INTO shxmas_clicker (annee, uuid, clics, niveau, jour, clics_jour)"
                    + " VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE clics = VALUES(clics), niveau = VALUES(niveau),"
                    + " jour = VALUES(jour), clics_jour = VALUES(clics_jour)")) {
                for (Object[] ligne : lot) {
                    r.setInt(1, annee);
                    r.setString(2, (String) ligne[0]);
                    r.setInt(3, (Integer) ligne[1]);
                    r.setInt(4, (Integer) ligne[2]);
                    r.setDate(5, ligne[3] == null ? null : java.sql.Date.valueOf((LocalDate) ligne[3]));
                    r.setInt(6, (Integer) ligne[4]);
                    r.addBatch();
                }
                r.executeBatch();
            }
        });
    }

    public void arreter() {
        if (ecriture != null) {
            ecriture.cancel();
            ecriture = null;
        }
        if (tache != null) {
            tache.cancel();
            tache = null;
        }
        tempete.arreter();
        grinch.arreter();
        for (BouleDoree b : dorees.values()) {
            scene.retirer(b);
        }
        dorees.clear();
        for (BouleDoree b : departs) {
            scene.retirer(b);
        }
        departs.clear();
        for (BouleVolante b : volantes) {
            scene.retirer(b);
        }
        volantes.clear();
        echarpes.clear();
        ecrire();
    }

    // ---- lecture

    public int clics(UUID uuid) {
        Donnees d = donnees.get(uuid);
        return d == null ? 0 : d.clics;
    }

    public int niveau(UUID uuid) {
        Donnees d = donnees.get(uuid);
        return d == null ? 0 : d.niveau;
    }

    /** Clics d'aujourd'hui (jour de Paris). */
    public int clicsJour(UUID uuid) {
        Donnees d = donnees.get(uuid);
        return d == null || !plugin.horloge().aujourdhui().equals(d.jour) ? 0 : d.clicsJour;
    }

    public boolean connu(UUID uuid) {
        return donnees.containsKey(uuid);
    }

    /**
     * Clics cumulés pour atteindre ce niveau : clics-niveau-1 × multiplicateur^(niveau-1), chaque niveau coûtant au plus
     * clics-max-par-niveau de plus que le précédent (0 = sans limite).
     */
    public int clicsRequis(int niveau) {
        Reglages r = reglages;
        if (niveau <= 0) {
            return 0;
        }
        if (r.maxParNiveau() <= 0 || niveau < r.bascule()) {
            return cumul(r.niveau1(), r.multiplicateur(), niveau);
        }
        long total = cumul(r.niveau1(), r.multiplicateur(), r.bascule() - 1) + (long) (niveau - r.bascule() + 1) * r.maxParNiveau();
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    private static int cumul(double niveau1, double multiplicateur, int niveau) {
        if (niveau <= 0) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, niveau1 * Math.pow(multiplicateur, niveau - 1)));
    }

    /** Premier niveau dont le coût (écart avec le précédent) atteint max ; au-delà, chaque niveau coûte max. */
    static int bascule(double niveau1, double multiplicateur, int max) {
        if (max <= 0) {
            return Integer.MAX_VALUE;
        }
        for (int n = 1; n < 10_000; n++) {
            if ((long) cumul(niveau1, multiplicateur, n) - cumul(niveau1, multiplicateur, n - 1) >= max) {
                return n;
            }
        }
        return Integer.MAX_VALUE;
    }

    public int recompense(int niveau) {
        Reglages r = reglages;
        return Math.max(0, Math.min(r.boulesBase() + niveau * r.boulesParNiveau(), r.boulesMax()));
    }

    // ---- bonhommes (fil principal)

    public void creer(Location position) {
        Location l = position.clone();
        l.setYaw(Math.round(l.getYaw()));
        ajouter(l);
        sauverBonhommes();
    }

    public boolean retirerProche(Location position) {
        double meilleure = 9;
        Bonhomme cible = null;
        for (Bonhomme b : bonhommes) {
            if (b.monde().equals(position.getWorld())) {
                double d = b.position().distanceSquared(position);
                if (d < meilleure) {
                    meilleure = d;
                    cible = b;
                }
            }
        }
        if (cible == null) {
            return false;
        }
        scene.retirer(cible);
        bonhommes.remove(cible);
        echarpes.clear();
        sauverBonhommes();
        return true;
    }

    private void sauverBonhommes() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of("Bonhommes de neige du clicker : monde x y z lacet (createclicker / removeclicker)."));
        List<String> lignes = new ArrayList<>();
        for (Bonhomme b : bonhommes) {
            Location l = b.position();
            lignes.add(l.getWorld().getName() + " " + l.getX() + " " + l.getY() + " " + l.getZ() + " " + Math.round(l.getYaw()));
        }
        yaml.set("bonhommes", lignes);
        try {
            yaml.save(fichierBonhommes);
        } catch (IOException e) {
            plugin.getLogger().severe("bonhommes.yml non écrit : " + e.getMessage());
        }
    }

    public int nombreBonhommes() {
        return bonhommes.size();
    }

    public List<Location> positions() {
        List<Location> out = new ArrayList<>();
        for (Bonhomme b : bonhommes) {
            out.add(b.position());
        }
        return out;
    }

    /** Arrêt du plugin : les bonhommes quittent la scène (les clients les retirent). */
    public void cacher() {
        for (Bonhomme b : bonhommes) {
            scene.retirer(b);
        }
    }

    // ---- tempête (commande du staff, placeholders)

    public void tempeteForcer(int minutes) {
        tempete.forcer(minutes);
    }

    public void tempeteStopper() {
        tempete.stopper();
    }

    public boolean tempeteActive() {
        return tempete.active();
    }

    /** Fin de la tempête en cours, ou null. */
    public java.time.ZonedDateTime tempeteFin() {
        return tempete.fin();
    }

    /** Début de la prochaine tempête, ou null. */
    public java.time.ZonedDateTime tempeteProchaine() {
        return tempete.prochaine(plugin.horloge().maintenant());
    }

    /** Le Grinch arrive tout de suite ; faux s'il est déjà là ou impossible (pas de modèle, pas de bonhomme). */
    public boolean grinchForcer() {
        return grinch.forcer();
    }

    /** Le Grinch en cours s'enfuit ; faux s'il n'y en a pas. */
    public boolean grinchStopper() {
        return grinch.stopper();
    }

    /** Des clics comptés venus d'ailleurs (coups sur le Grinch) : niveaux et récompenses comme au bonhomme. */
    void clicExterne(Player joueur, int clics) {
        Donnees d = donnees.computeIfAbsent(joueur.getUniqueId(), k -> new Donnees());
        List<Integer> niveaux = new ArrayList<>(2);
        synchronized (d) {
            d.pseudo = joueur.getName();
            ajouterClics(d, clics, niveaux);
        }
        modifies.add(joueur.getUniqueId());
        if (!niveaux.isEmpty()) {
            monter(joueur, niveaux, null);
        }
    }

    private void apresTempete() {
        annoncerClassement(tempete.joueursDuMonde());
    }

    // ---- chaque tick

    private void tic() {
        long t = scene.tick();
        tempete.tic(t);
        grinch.tic(t);
        if (t % 10 == 0) {
            ticEcharpes();
        }
        Iterator<Map.Entry<UUID, BouleDoree>> it = dorees.entrySet().iterator();
        while (it.hasNext()) {
            BouleDoree b = it.next().getValue();
            if (b.finie(t) || Bukkit.getPlayer(b.proprietaire()) == null) {
                it.remove();
                departs.add(b);
            }
        }
        departs.removeIf(b -> {
            if (b.partir(t)) {
                scene.retirer(b);
                return true;
            }
            return false;
        });
        volantes.removeIf(v -> {
            if (v.arrivee(t)) {
                scene.retirer(v);
                Player p = Bukkit.getPlayer(v.proprietaire());
                Son son = reglages.sonVolee();
                if (p != null && son != null) {
                    p.playSound(p.getLocation(), son.son(), son.volume(),
                            son.hauteur() * (0.9f + ThreadLocalRandom.current().nextFloat() * 0.2f));
                }
                return true;
            }
            return false;
        });
    }

    // ---- clics

    @EventHandler
    public void onDepart(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        derniersClics.remove(uuid);
        plugin.sync(() -> echarpes.remove(uuid));
    }

    @Override
    public void montre(Bonhomme bonhomme, Player joueur) {
        if (estEcharpe(joueur.getUniqueId(), bonhomme)) {
            bonhomme.lueurEcharpe(joueur, true, reglages.couleurEcharpe());
        }
    }

    /** Clic sur la zone d'un bonhomme (fil principal) : s'il compte, le bonhomme saute et tout ce qui suit le clic a lieu. */
    @Override
    public void clic(Bonhomme bonhomme, Player joueur) {
        Reglages r = reglages;
        UUID uuid = joueur.getUniqueId();
        Donnees d = donnees.computeIfAbsent(uuid, k -> new Donnees());
        List<Integer> niveaux = new ArrayList<>(2);
        int gain;
        int serie;
        boolean echarpe = estEcharpe(uuid, bonhomme);
        synchronized (d) {
            Location ici = joueur.getLocation();
            boolean bouge = d.derniere == null || !Objects.equals(d.derniere.getWorld(), ici.getWorld());
            if (!bouge) {
                double dx = ici.getX() - d.derniere.getX();
                double dz = ici.getZ() - d.derniere.getZ();
                bouge = dx * dx + dz * dz > r.distanceMin() * r.distanceMin();
            }
            if (bouge) {
                d.immobiles = 0;
                d.derniere = ici;
            } else {
                d.immobiles++;
            }
            if (d.immobiles >= r.immobiles()) {
                plugin.son("refus", joueur);
                joueur.showTitle(Title.title(Component.empty(), MiniMessage.miniMessage().deserialize(antiAfk),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1000), Duration.ofMillis(500))));
                return;
            }
            long maintenant = System.currentTimeMillis();
            long intervalle = 1000L / Math.max(1, r.maxCps());
            Long dernier = derniersClics.get(uuid);
            if (dernier != null && maintenant - dernier < intervalle) {
                return;
            }
            derniersClics.put(uuid, maintenant);
            d.serie = d.dernierMs > 0 && maintenant - d.dernierMs <= r.seriePauseMs() ? d.serie + 1 : 1;
            d.dernierMs = maintenant;
            d.pseudo = joueur.getName();
            gain = (echarpe ? r.multEcharpe() : 1) * tempete.multiplicateur();
            ajouterClics(d, gain, niveaux);
            serie = d.serie;
        }
        modifies.add(uuid);
        jouerClic(joueur, serie, r);
        particules.jouerPour(joueur, bonhomme.tete());
        bonhomme.clique(joueur);
        echarpeApresClic(joueur, r);
        doreeApresClic(joueur, d, bonhomme, r);
        afficherBarre(joueur, d, echarpe);
        classementApresClic(joueur, d);
        if (!niveaux.isEmpty()) {
            monter(joueur, niveaux, bonhomme);
        }
    }

    /** Ajoute des clics comptés et note les niveaux atteints (données verrouillées par l'appelant). */
    private void ajouterClics(Donnees d, int gain, List<Integer> niveaux) {
        d.clics = (int) Math.min(Integer.MAX_VALUE, (long) d.clics + gain);
        LocalDate aujourdhui = plugin.horloge().aujourdhui();
        if (!aujourdhui.equals(d.jour)) {
            d.jour = aujourdhui;
            d.clicsJour = 0;
        }
        d.clicsJour = (int) Math.min(Integer.MAX_VALUE, (long) d.clicsJour + gain);
        while (niveaux.size() < NIVEAUX_PAR_CLIC && d.clics >= clicsRequis(d.niveau + 1)) {
            d.niveau++;
            niveaux.add(d.niveau);
        }
    }

    /** Son du clic : la note monte pendant une série (gamme: neige ou cloche dans config.yml). */
    private void jouerClic(Player joueur, int serie, Reglages r) {
        Son son = sonClic;
        int note = r.notes()[Math.min(r.notes().length - 1, (serie - 1) / r.clicsParNote())];
        Location ici = joueur.getLocation();
        switch (r.gamme()) {
            case "neige" -> {
                if (son != null) {
                    joueur.playSound(ici, son.son(), son.volume(), hauteur(r.hauteurDepart(), note));
                }
            }
            case "cloche" -> {
                if (son != null) {
                    son.jouer(joueur);
                }
                if (r.cloche() != null) {
                    joueur.playSound(ici, r.cloche().son(), r.cloche().volume(), hauteur(r.clocheDepart(), note));
                }
            }
            default -> {
                if (son != null) {
                    son.jouer(joueur);
                }
            }
        }
    }

    static float hauteur(float depart, int demiTons) {
        return (float) Math.max(0.5, Math.min(2.0, depart * Math.pow(2, demiTons / 12.0)));
    }

    private void afficherBarre(Player joueur, Donnees d, boolean echarpe) {
        int niveau = d.niveau;
        Messages m = plugin.messages();
        String mult = (echarpe ? m.brut("clicker.barre-echarpe", "%x%", String.valueOf(reglages.multEcharpe())) : "")
                + (tempete.active() ? m.brut("clicker.barre-tempete", "%x%", String.valueOf(tempete.multiplicateur())) : "");
        String cadeau = estPalier(niveau + 1) ? m.brut("clicker.barre-cadeau", "%gift%", nomPalier(niveau + 1)) : "";
        String texte = Messages.remplacer(barre == null ? "" : barre,
                "%clicks%", Textes.nombre(d.clics), "%required%", Textes.nombre(clicsRequis(niveau + 1)),
                "%level%", String.valueOf(niveau), "%next_reward%", String.valueOf(recompense(niveau + 1)),
                "%mult%", mult, "%gift%", cadeau);
        joueur.sendActionBar(MiniMessage.miniMessage().deserialize(texte));
    }

    // ---- niveaux et paliers

    boolean estPalier(int niveau) {
        Reglages r = reglages;
        return r.palierPas() > 0 && !r.palierCommandes().isEmpty() && niveau >= r.palierDepuis()
                && (niveau - r.palierDepuis()) % r.palierPas() == 0;
    }

    private int indexPalier(int niveau) {
        Reglages r = reglages;
        return Math.floorMod((niveau - r.palierDepuis()) / r.palierPas(), r.palierCommandes().size());
    }

    String nomPalier(int niveau) {
        List<String> noms = plugin.messages().lignes("clicker.paliers.noms");
        if (noms.isEmpty()) {
            return "";
        }
        return noms.get(Math.min(noms.size() - 1, indexPalier(niveau)));
    }

    /** Prochain palier après ce niveau, ou -1. */
    int prochainPalier(int niveau) {
        Reglages r = reglages;
        if (r.palierPas() <= 0 || r.palierCommandes().isEmpty()) {
            return -1;
        }
        if (niveau < r.palierDepuis()) {
            return r.palierDepuis();
        }
        return r.palierDepuis() + ((niveau - r.palierDepuis()) / r.palierPas() + 1) * r.palierPas();
    }

    /** Niveaux atteints (fil principal) : boules, fête, paliers, tampon de la carte. */
    private void monter(Player joueur, List<Integer> niveaux, Bonhomme bonhomme) {
        Reglages r = reglages;
        Messages m = plugin.messages();
        int total = 0;
        int palier = -1;
        for (int niveau : niveaux) {
            int montant = recompense(niveau);
            total += montant;
            if (joueur.isOnline() && montant > 0) {
                plugin.boules().donner(joueur, montant);
            }
            if (estPalier(niveau)) {
                palier = niveau;
                Console.executer(plugin.getLogger(), r.palierCommandes().get(indexPalier(niveau)), "{joueur}", joueur.getName(),
                        "{uuid}", joueur.getUniqueId().toString());
            }
            plugin.carte().niveauClicker(joueur.getUniqueId(), joueur.getName(), niveau);
        }
        if (!joueur.isOnline()) {
            return;
        }
        int dernier = niveaux.get(niveaux.size() - 1);
        String boules = String.valueOf(total);
        if (palier > 0) {
            String cadeau = nomPalier(palier);
            joueur.showTitle(Title.title(m.texte("clicker.palier.titre", "{niveau}", String.valueOf(palier)),
                    m.texte("clicker.palier.sous-titre", "{boules}", boules, "{cadeau}", cadeau),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2200), Duration.ofMillis(500))));
            m.envoyer(joueur, "clicker.palier.chat", "{niveau}", String.valueOf(palier), "{boules}", boules, "{cadeau}", cadeau);
            plugin.son("clicker-palier", joueur);
        } else {
            int prochain = prochainPalier(dernier);
            String cle = prochain > 0 ? "clicker.fete.sous-titre" : "clicker.fete.sous-titre-sans-palier";
            joueur.showTitle(Title.title(m.texte("clicker.fete.titre", "{niveau}", String.valueOf(dernier)),
                    m.texte(cle, "{boules}", boules, "{palier}", String.valueOf(prochain),
                            "{reste}", String.valueOf(Math.max(0, prochain - dernier))),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1400), Duration.ofMillis(400))));
            if (r.chatChaqueNiveau() && niveauTexte != null && !niveauTexte.isEmpty()) {
                joueur.sendMessage(MiniMessage.miniMessage().deserialize(niveauTexte.replace("%level%", String.valueOf(dernier))
                        .replace("%amount%", boules)));
            }
            plugin.son("clicker-niveau", joueur);
        }
        if (r.danse() && bonhomme != null) {
            bonhomme.danserPour(joueur);
        }
        if (bonhomme != null) {
            envolerBoules(joueur, bonhomme, Math.min(r.boulesVolantes(), total));
        }
    }

    /** Des boules sortent du ventre du bonhomme et volent jusqu'au joueur (effet, les boules sont déjà données). */
    private void envolerBoules(Player joueur, Bonhomme b, int nombre) {
        if (nombre <= 0) {
            return;
        }
        ThreadLocalRandom h = ThreadLocalRandom.current();
        Location de = b.position().add(0, 1.0 * b.echelle(), 0);
        // Arrivée à hauteur de taille, un peu devant le joueur (pas dans sa caméra)
        Location pied = joueur.getLocation();
        double dx = de.getX() - pied.getX(), dz = de.getZ() - pied.getZ();
        double d = Math.max(0.01, Math.hypot(dx, dz));
        double avance = Math.min(0.9, d * 0.4);
        Location vers = pied.clone().add(dx / d * avance, 0.75, dz / d * avance);
        long t = scene.tick();
        for (int i = 0; i < nombre; i++) {
            Vector3f rel = new Vector3f((float) (vers.getX() - de.getX() + h.nextDouble(-0.25, 0.25)),
                    (float) (vers.getY() - de.getY() + h.nextDouble(-0.15, 0.15)),
                    (float) (vers.getZ() - de.getZ() + h.nextDouble(-0.25, 0.25)));
            BouleVolante v = new BouleVolante(de, rel, joueur.getUniqueId(), t + 2L * i + 1, 0.7f + h.nextFloat() * 0.4f);
            volantes.add(v);
            scene.ajouter(v);
        }
    }

    // ---- écharpe ×2

    private boolean estEcharpe(UUID uuid, Bonhomme b) {
        Echarpe e = echarpes.get(uuid);
        return e != null && e.index >= 0 && e.index < bonhommes.size() && bonhommes.get(e.index) == b
                && System.currentTimeMillis() < e.fin;
    }

    private void echarpeApresClic(Player joueur, Reglages r) {
        if (!r.echarpeActif() || bonhommes.isEmpty()) {
            return;
        }
        long maintenant = System.currentTimeMillis();
        Echarpe e = echarpes.computeIfAbsent(joueur.getUniqueId(), k -> {
            Echarpe n = new Echarpe();
            n.prochaine = maintenant + intervalleEcharpe(r);
            return n;
        });
        e.dernierClic = maintenant;
    }

    private static long intervalleEcharpe(Reglages r) {
        int min = Math.min(r.echarpeMin(), r.echarpeMax());
        int max = Math.max(r.echarpeMin(), r.echarpeMax());
        return 1000L * ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    /**
     * Toutes les 10 ticks : de temps en temps, l'écharpe d'un bonhomme brille pour un joueur qui clique (lui seul la
     * voit) et compte double pendant quelques secondes ; puis elle s'éteint jusqu'à la prochaine fois.
     */
    private void ticEcharpes() {
        Reglages r = reglages;
        long maintenant = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Echarpe>> it = echarpes.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Echarpe> en = it.next();
            Echarpe e = en.getValue();
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            boolean allumee = e.index >= 0 && e.index < bonhommes.size();
            if (!r.echarpeActif() || bonhommes.isEmpty() || maintenant - e.dernierClic > r.echarpeInactif() * 1000L) {
                if (allumee) {
                    bonhommes.get(e.index).lueurEcharpe(p, false, 0);
                }
                it.remove();
                continue;
            }
            if (allumee && maintenant >= e.fin) {
                bonhommes.get(e.index).lueurEcharpe(p, false, 0);
                e.index = -1;
                e.prochaine = maintenant + intervalleEcharpe(r);
                continue;
            }
            if (!allumee && maintenant >= e.prochaine) {
                e.index = ThreadLocalRandom.current().nextInt(bonhommes.size());
                e.fin = maintenant + r.echarpeDuree() * 1000L;
                Bonhomme b = bonhommes.get(e.index);
                b.lueurEcharpe(p, true, r.couleurEcharpe());
                if (r.sonEcharpe() != null) {
                    p.playSound(b.tete(), r.sonEcharpe().son(), r.sonEcharpe().volume(), r.sonEcharpe().hauteur());
                }
                p.showTitle(Title.title(Component.empty(), plugin.messages().texte("clicker.echarpe.debut",
                                "{secondes}", String.valueOf(r.echarpeDuree()), "{x}", String.valueOf(r.multEcharpe())),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(300))));
                allumee = true;
            }
            if (allumee) {
                Bonhomme b = bonhommes.get(e.index);
                if (!r.particulesEcharpe().vide() && b.monde().equals(p.getWorld())) {
                    r.particulesEcharpe().jouerPour(p, b.tete());
                }
            }
        }
    }

    // ---- boule dorée

    private void doreeApresClic(Player joueur, Donnees d, Bonhomme b, Reglages r) {
        UUID uuid = joueur.getUniqueId();
        if (!r.doreeActif() || r.gains().isEmpty() || dorees.containsKey(uuid)) {
            return;
        }
        int depuis;
        synchronized (d) {
            depuis = ++d.depuisDoree;
        }
        boolean garantie = r.doreeGarantie() > 0 && depuis >= r.doreeGarantie();
        if (!garantie && (r.doreeChance() <= 0 || ThreadLocalRandom.current().nextInt(r.doreeChance()) != 0)) {
            return;
        }
        Location lieu = placeDoree(joueur, b, r);
        if (lieu == null) {
            return;
        }
        synchronized (d) {
            d.depuisDoree = 0;
        }
        BouleDoree boule = new BouleDoree(lieu, r.doreeTaille(), uuid, r.doreeCouleur(), scene.tick(), r.doreeDuree(), this::attrape);
        dorees.put(uuid, boule);
        scene.ajouter(boule);
        if (r.sonDoree() != null) {
            joueur.playSound(lieu, r.sonDoree().son(), r.sonDoree().volume(), r.sonDoree().hauteur());
        }
    }

    /** Une place à côté du bonhomme, du côté du joueur, à portée de main et dans l'air ; null si rien ne va. */
    private static Location placeDoree(Player joueur, Bonhomme b, Reglages r) {
        Location base = b.position();
        Location pied = joueur.getLocation();
        double dx = pied.getX() - base.getX(), dz = pied.getZ() - base.getZ();
        double longueur = Math.hypot(dx, dz);
        if (longueur < 0.01) {
            dx = 0;
            dz = 1;
            longueur = 1;
        }
        dx /= longueur;
        dz /= longueur;
        ThreadLocalRandom h = ThreadLocalRandom.current();
        Location oeil = joueur.getEyeLocation();
        for (int essai = 0; essai < 8; essai++) {
            double a = Math.toRadians(h.nextDouble(-70, 70));
            double cx = dx * Math.cos(a) - dz * Math.sin(a), cz = dx * Math.sin(a) + dz * Math.cos(a);
            double rayon = h.nextDouble(Math.min(r.doreeDistMin(), r.doreeDistMax()), Math.max(r.doreeDistMin(), r.doreeDistMax()) + 1e-6) * b.echelle();
            double haut = h.nextDouble(Math.min(r.doreeHautMin(), r.doreeHautMax()), Math.max(r.doreeHautMin(), r.doreeHautMax()) + 1e-6) * b.echelle();
            Location l = base.clone().add(cx * rayon, haut, cz * rayon);
            if (l.distanceSquared(oeil) > 3.0 * 3.0 || !l.getBlock().isPassable()) {
                continue;
            }
            return l;
        }
        return null;
    }

    /** Le joueur a touché sa boule dorée : un gain tiré au sort, montré au centre de l'écran. */
    private void attrape(BouleDoree boule, Player joueur) {
        UUID uuid = joueur.getUniqueId();
        if (dorees.get(uuid) != boule) {
            return;
        }
        dorees.remove(uuid);
        scene.retirer(boule);
        Reglages r = reglages;
        Messages m = plugin.messages();
        Location centre = boule.centre();
        if (!r.particulesAttrape().vide()) {
            r.particulesAttrape().jouerPour(joueur, centre);
        }
        if (r.sonAttrape() != null) {
            joueur.playSound(centre, r.sonAttrape().son(), r.sonAttrape().volume(), r.sonAttrape().hauteur());
        }
        Gain g = tirer(r.gains());
        List<Integer> niveaux = new ArrayList<>(2);
        if (g.clics() > 0) {
            Donnees d = donnees.computeIfAbsent(uuid, k -> new Donnees());
            synchronized (d) {
                ajouterClics(d, g.clics(), niveaux);
            }
            modifies.add(uuid);
        }
        if (g.boules() > 0) {
            plugin.boules().donner(joueur, g.boules());
        }
        String cleGain = g.boules() > 0 ? "clicker.doree.gain-boules" : "clicker.doree.gain-clics";
        Component sousTitre = m.texte(cleGain, "{boules}", String.valueOf(g.boules()), "{clics}", Textes.nombre(g.clics()));
        Component titre = g.titre().isEmpty() ? Component.empty() : m.texte("clicker.doree." + g.titre() + "-titre");
        joueur.showTitle(Title.title(titre, sousTitre,
                Title.Times.times(Duration.ZERO, Duration.ofMillis(g.titre().isEmpty() ? 1000 : 2000), Duration.ofMillis(300))));
        if (!g.titre().isEmpty()) {
            plugin.son("clicker-doree-" + g.titre(), joueur);
        }
        if (g.titre().equals("jackpot")) {
            for (Player p : tempete.joueursDuMonde()) {
                m.envoyer(p, "clicker.doree.jackpot-monde", "{joueur}", joueur.getName(), "{boules}", String.valueOf(g.boules()));
            }
        }
        if (!niveaux.isEmpty()) {
            Bonhomme proche = plusProche(joueur.getLocation());
            monter(joueur, niveaux, proche);
        }
    }

    static Gain tirer(List<Gain> gains) {
        double total = 0;
        for (Gain g : gains) {
            total += g.poids();
        }
        double x = ThreadLocalRandom.current().nextDouble(total);
        for (Gain g : gains) {
            x -= g.poids();
            if (x < 0) {
                return g;
            }
        }
        return gains.get(gains.size() - 1);
    }

    private Bonhomme plusProche(Location l) {
        Bonhomme meilleur = null;
        double d = Double.MAX_VALUE;
        for (Bonhomme b : bonhommes) {
            if (b.monde().equals(l.getWorld())) {
                double x = b.position().distanceSquared(l);
                if (x < d) {
                    d = x;
                    meilleur = b;
                }
            }
        }
        return meilleur;
    }

    // ---- classement du jour

    /** Les meilleurs clics d'aujourd'hui (recalculés au plus toutes les 5 secondes). */
    public List<Place> topJour() {
        long maintenant = System.currentTimeMillis();
        if (maintenant - topCalculeMs < 5000) {
            return top;
        }
        topCalculeMs = maintenant;
        LocalDate aujourdhui = plugin.horloge().aujourdhui();
        List<Place> tous = new ArrayList<>();
        for (Map.Entry<UUID, Donnees> e : donnees.entrySet()) {
            Donnees d = e.getValue();
            if (aujourdhui.equals(d.jour) && d.clicsJour > 0) {
                tous.add(new Place(e.getKey(), d.pseudo, d.clicsJour));
            }
        }
        tous.sort(Comparator.comparingInt(Place::clics).reversed());
        int n = Math.min(tous.size(), reglages.places());
        List<Place> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Place p = tous.get(i);
            String nom = p.pseudo();
            if (nom == null) {
                nom = Bukkit.getOfflinePlayer(p.uuid()).getName();
            }
            out.add(new Place(p.uuid(), nom == null ? "?" : nom, p.clics()));
        }
        top = List.copyOf(out);
        return top;
    }

    /** Place d'aujourd'hui (1 = premier), 0 sans clic aujourd'hui. */
    public int rangJour(UUID uuid) {
        int mes = clicsJour(uuid);
        if (mes <= 0) {
            return 0;
        }
        LocalDate aujourdhui = plugin.horloge().aujourdhui();
        int devant = 0;
        for (Donnees d : donnees.values()) {
            if (aujourdhui.equals(d.jour) && d.clicsJour > mes) {
                devant++;
            }
        }
        return devant + 1;
    }

    /** Un joueur qui entre dans le top du jour ou y monte reçoit une ligne, une fois par place gagnée. */
    private void classementApresClic(Player joueur, Donnees d) {
        long maintenant = System.currentTimeMillis();
        if (maintenant - d.classementVuMs < 2000) {
            return;
        }
        d.classementVuMs = maintenant;
        List<Place> t = topJour();
        int place = 0;
        for (int i = 0; i < t.size(); i++) {
            if (t.get(i).uuid().equals(joueur.getUniqueId())) {
                place = i + 1;
                break;
            }
        }
        if (place == 0) {
            return;
        }
        LocalDate aujourdhui = plugin.horloge().aujourdhui();
        if (!aujourdhui.equals(d.jourPlace)) {
            d.jourPlace = aujourdhui;
            d.meilleurePlace = 0;
        }
        if (d.meilleurePlace == 0 || place < d.meilleurePlace) {
            d.meilleurePlace = place;
            plugin.messages().envoyer(joueur, "clicker.classement.entree", "{place}", nomPlace(place));
        }
    }

    String nomPlace(int place) {
        return place == 1 ? plugin.messages().brut("clicker.classement.premier")
                : plugin.messages().brut("clicker.classement.nieme", "{n}", String.valueOf(place));
    }

    /** Le top du jour en chat (fin de tempête) : les places, puis la sienne à chacun qui n'y est pas. */
    void annoncerClassement(List<Player> destinataires) {
        topCalculeMs = 0;
        List<Place> t = topJour();
        if (t.isEmpty() || destinataires.isEmpty()) {
            return;
        }
        Messages m = plugin.messages();
        List<String> lignes = new ArrayList<>();
        lignes.add(m.brut("clicker.classement.titre"));
        for (int i = 0; i < t.size(); i++) {
            lignes.add(m.brut("clicker.classement.ligne", "{place}", nomPlace(i + 1), "{joueur}", t.get(i).pseudo(),
                    "{clics}", Textes.nombre(t.get(i).clics())));
        }
        for (Player p : destinataires) {
            for (String l : lignes) {
                if (!l.isEmpty()) {
                    p.sendMessage(Messages.legacy(l));
                }
            }
            boolean dedans = t.stream().anyMatch(x -> x.uuid().equals(p.getUniqueId()));
            int rang = dedans ? 0 : rangJour(p.getUniqueId());
            if (rang > 0) {
                m.envoyer(p, "clicker.classement.toi", "{place}", nomPlace(rang), "{clics}", Textes.nombre(clicsJour(p.getUniqueId())));
            }
        }
    }
}
