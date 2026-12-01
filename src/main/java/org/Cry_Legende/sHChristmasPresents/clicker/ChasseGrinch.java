package org.Cry_Legende.sHChristmasPresents.clicker;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.Cry_Legende.sHChristmasPresents.SHChristmasPresents;
import org.Cry_Legende.sHChristmasPresents.commun.Console;
import org.Cry_Legende.sHChristmasPresents.commun.Messages;
import org.Cry_Legende.sHChristmasPresents.commun.Particules;
import org.Cry_Legende.sHChristmasPresents.commun.Son;
import org.Cry_Legende.sHChristmasPresents.rendu.Scene;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Le Grinch voleur : quelques fois par jour, à une heure tirée au sort (la même pour tout le jour, même après un
 * redémarrage), il est annoncé à tout le serveur, puis arrive au village, marche lentement d'un bonhomme à l'autre et
 * vole leur carotte. Les joueurs le touchent pour l'attraper : chacun gagne des boules selon ses propres coups (comptés
 * au plus coups-par-seconde fois par seconde, et plafonnés), donc personne ne rafle tout. Attrapé, il rend les
 * carottes ; sinon il s'enfuit au bout de duree-secondes et les carottes reviennent. Fil principal.
 */
final class ChasseGrinch {

    private record Reglages(boolean actif, int passages, int heureMin, int heureMax, int ecartMin, List<int[]> interdits,
                            int eviterTempete, List<String> phases, int annonceAvant, int duree, double vitesse,
                            double vitesseFuite, int objectifBase, int objectifParJoueur, double coupsParSeconde,
                            int coupsParBoule, int boulesMax, int bonusAttrape, int coupsMinBonus, double distanceDepart,
                            List<String> commandesAnnonce, List<String> commandesArrivee, List<String> commandesAttrape,
                            List<String> commandesFuite, BossBar.Color couleur, BossBar.Overlay style, Son sonRire,
                            Son sonVol, Son sonCoup, Particules particulesCoup, Particules particulesVol,
                            Particules particulesDepart) {
    }

    private enum Moment { RIEN, ANNONCE, ACTIF }

    private static final class Participant {
        int coups;
        long dernier = Long.MIN_VALUE / 2;
        String pseudo;
    }

    private final SHChristmasPresents plugin;
    private final Scene scene;
    private final List<Bonhomme> bonhommes;
    private final Clicker clicker;
    private final Tempete tempete;
    private Reglages r;
    private ModeleGrinch modele;

    private LocalDate jourPlanning;
    private List<ZonedDateTime> planning = List.of();
    private final Set<ZonedDateTime> faits = new HashSet<>();
    private Moment moment = Moment.RIEN;
    private ZonedDateTime arrivee;
    private ZonedDateTime fuiteA;
    private Grinch grinch;
    private Location depart;
    private final List<Integer> ordre = new ArrayList<>();
    private int etape;
    private long voleA = -1;
    private int vols;
    private boolean attrape;
    private boolean fini;
    private int progres;
    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private BossBar barre;
    private final Set<UUID> voientBarre = new HashSet<>();
    private long tick;
    private long nezRetourA = -1;

    ChasseGrinch(SHChristmasPresents plugin, Scene scene, List<Bonhomme> bonhommes, Clicker clicker, Tempete tempete) {
        this.plugin = plugin;
        this.scene = scene;
        this.bonhommes = bonhommes;
        this.clicker = clicker;
        this.tempete = tempete;
    }

    void configurer(ConfigurationSection c) {
        java.util.logging.Logger log = plugin.getLogger();
        List<int[]> interdits = new ArrayList<>();
        for (String s : c == null ? List.<String>of() : c.getStringList("creneaux-interdits")) {
            int[] v = creneau(s);
            if (v != null) {
                interdits.add(v);
            } else {
                log.warning("config.yml, grinch.creneaux-interdits : « " + s + " » ignoré, attendu « HH:MM-HH:MM »");
            }
        }
        r = new Reglages(
                c == null || c.getBoolean("actif", true),
                c == null ? 3 : Math.max(0, c.getInt("passages-par-jour", 3)),
                c == null ? 10 : c.getInt("heure-min", 10), c == null ? 23 : c.getInt("heure-max", 23),
                c == null ? 60 : Math.max(0, c.getInt("ecart-min-minutes", 60)),
                List.copyOf(interdits),
                c == null ? 3 : Math.max(0, c.getInt("eviter-tempete-minutes", 3)),
                c == null ? List.of("village") : c.getStringList("phases"),
                c == null ? 120 : Math.max(0, c.getInt("annonce-avant-secondes", 120)),
                c == null ? 150 : Math.max(30, c.getInt("duree-secondes", 150)),
                c == null ? 1.0 : c.getDouble("vitesse", 1.0), c == null ? 2.6 : c.getDouble("vitesse-fuite", 2.6),
                c == null ? 60 : Math.max(1, c.getInt("objectif.base", 60)),
                c == null ? 60 : Math.max(0, c.getInt("objectif.par-joueur", 60)),
                c == null ? 2.5 : Math.max(0.2, c.getDouble("coups-par-seconde", 2.5)),
                c == null ? 4 : Math.max(1, c.getInt("recompense.coups-par-boule", 4)),
                c == null ? 25 : Math.max(0, c.getInt("recompense.boules-max", 25)),
                c == null ? 5 : Math.max(0, c.getInt("recompense.bonus-attrape", 5)),
                c == null ? 10 : Math.max(0, c.getInt("recompense.coups-min-bonus", 10)),
                c == null ? 14 : c.getDouble("distance-depart", 14),
                c == null ? List.of() : c.getStringList("commandes-annonce"),
                c == null ? List.of() : c.getStringList("commandes-arrivee"),
                c == null ? List.of() : c.getStringList("commandes-attrape"),
                c == null ? List.of() : c.getStringList("commandes-fuite"),
                couleur(c == null ? null : c.getString("barre.couleur")),
                style(c == null ? null : c.getString("barre.style")),
                Son.lire(c == null ? null : c.getString("sons.rire")),
                Son.lire(c == null ? null : c.getString("sons.vol")),
                Son.lire(c == null ? null : c.getString("sons.coup")),
                Particules.lire(c == null ? List.of() : c.getStringList("particules.coup"), log, "config.yml, grinch.particules.coup"),
                Particules.lire(c == null ? List.of() : c.getStringList("particules.vol"), log, "config.yml, grinch.particules.vol"),
                Particules.lire(c == null ? List.of() : c.getStringList("particules.depart"), log, "config.yml, grinch.particules.depart"));
        modele = chargerModele(log);
        jourPlanning = null;
    }

    /** modeles/grinch.yml du dossier du plugin (copié du jar la première fois). */
    private ModeleGrinch chargerModele(java.util.logging.Logger log) {
        File f = new File(plugin.getDataFolder(), "modeles/grinch.yml");
        try {
            if (!f.exists()) {
                plugin.saveResource("modeles/grinch.yml", false);
            }
            ModeleGrinch m = ModeleGrinch.lire(YamlConfiguration.loadConfiguration(f), log);
            if (m != null) {
                return m;
            }
            log.warning("modeles/grinch.yml sans pièce lisible : modèle du jar utilisé");
        } catch (RuntimeException e) {
            log.warning("modeles/grinch.yml illisible (" + e.getMessage() + ") : modèle du jar utilisé");
        }
        try (InputStream in = plugin.getResource("modeles/grinch.yml")) {
            return in == null ? null : ModeleGrinch.lire(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)), log);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    // ---- commandes du staff

    /** Le Grinch arrive tout de suite (annonce d'arrivée comprise). */
    boolean forcer() {
        if (moment == Moment.ACTIF || modele == null || bonhommes.isEmpty()) {
            return false;
        }
        commencer(plugin.horloge().maintenant());
        return true;
    }

    boolean stopper() {
        if (moment != Moment.ACTIF) {
            moment = Moment.RIEN;
            return false;
        }
        terminer(false);
        return true;
    }

    boolean actif() {
        return moment == Moment.ACTIF;
    }

    // ---- planning

    /** Heures de passage du jour : tirées avec le jour pour graine, donc les mêmes après un redémarrage. */
    private void planifier(ZonedDateTime maintenant) {
        LocalDate jour = maintenant.toLocalDate();
        if (jour.equals(jourPlanning)) {
            return;
        }
        jourPlanning = jour;
        faits.clear();
        List<ZonedDateTime> out = new ArrayList<>();
        Random h = new Random(jour.toEpochDay() * 7919L + 104729L);
        int debut = r.heureMin() * 60, fin = r.heureMax() * 60;
        for (int essai = 0; essai < 600 && out.size() < r.passages() && fin > debut; essai++) {
            int minute = debut + h.nextInt(fin - debut);
            ZonedDateTime t = maintenant.with(LocalTime.of(minute / 60, minute % 60));
            if (permis(t) && out.stream().allMatch(o -> Math.abs(Duration.between(o, t).toMinutes()) >= r.ecartMin())) {
                out.add(t);
            }
        }
        Collections.sort(out);
        planning = List.copyOf(out);
        StringBuilder txt = new StringBuilder();
        for (ZonedDateTime t : planning) {
            txt.append(txt.length() == 0 ? "" : ", ").append(t.toLocalTime());
        }
        plugin.getLogger().info("Grinch du " + jour + " : " + (planning.isEmpty() ? "aucun passage" : txt));
    }

    /** Un passage à cette heure n'empiète ni sur une tempête, ni sur un créneau interdit (annonce et fuite comprises). */
    private boolean permis(ZonedDateTime t) {
        ZonedDateTime de = t.minusSeconds(r.annonceAvant() + 60L), a = t.plusSeconds(r.duree() + 60L);
        for (ZonedDateTime d = de; !d.isAfter(a); d = d.plusMinutes(1)) {
            int m = d.getHour() * 60 + d.getMinute();
            for (int[] c : r.interdits()) {
                if (m >= c[0] && m < c[1]) {
                    return false;
                }
            }
            if (tempete.dansFenetre(d.getMinute(), r.eviterTempete())) {
                return false;
            }
        }
        return true;
    }

    // ---- chaque tick

    void tic(long t) {
        tick = t;
        if (r == null) {
            return;
        }
        if (nezRetourA >= 0 && t >= nezRetourA) {
            rendreCarottes();
            nezRetourA = -1;
        }
        if (moment == Moment.ACTIF) {
            avancer();
            if (t % 10 == 0) {
                mettreAJourBarre();
            }
            return;
        }
        if (t % 20 != 0 || !r.actif() || modele == null || bonhommes.isEmpty()) {
            return;
        }
        ZonedDateTime maintenant = plugin.horloge().maintenant();
        if (!plugin.dates().gains(maintenant) || !r.phases().contains(plugin.dates().phase(maintenant).id())) {
            return;
        }
        planifier(maintenant);
        for (ZonedDateTime p : planning) {
            if (faits.contains(p)) {
                continue;
            }
            long secondes = Duration.between(maintenant, p).getSeconds();
            if (secondes <= 0 && secondes > -60) {
                faits.add(p);
                moment = Moment.RIEN;
                if (!Bukkit.getOnlinePlayers().isEmpty() && !tempete.active()) {
                    commencer(maintenant);
                }
                return;
            }
            if (secondes < -60) {
                faits.add(p);
                moment = Moment.RIEN;
                continue;
            }
            if (secondes <= r.annonceAvant() && moment == Moment.RIEN) {
                moment = Moment.ANNONCE;
                Console.executer(plugin.getLogger(), r.commandesAnnonce(), "{minutes}", String.valueOf(Math.max(1, Math.round(secondes / 60.0))),
                        "{secondes}", String.valueOf(secondes));
            }
            return;
        }
    }

    private void commencer(ZonedDateTime maintenant) {
        moment = Moment.ACTIF;
        arrivee = maintenant;
        fuiteA = maintenant.plusSeconds(r.duree());
        attrape = false;
        fini = false;
        progres = 0;
        vols = 0;
        etape = 0;
        voleA = -1;
        participants.clear();
        ordre.clear();
        for (int i = 0; i < bonhommes.size(); i++) {
            ordre.add(i);
        }
        Collections.shuffle(ordre);
        depart = pointDeDepart();
        grinch = new Grinch(depart, modele, 64, this::sol, this::touche);
        scene.ajouter(grinch);
        allerAuBonhomme();
        Console.executer(plugin.getLogger(), r.commandesArrivee());
        Messages m = plugin.messages();
        Title titre = Title.title(m.texte("grinch.titre"), m.texte("grinch.sous-titre"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2500), Duration.ofMillis(700)));
        for (Player p : joueursDuMonde()) {
            p.showTitle(titre);
        }
        if (r.sonRire() != null) {
            r.sonRire().jouer(depart);
        }
        r.particulesDepart().jouer(depart.clone().add(0, 1, 0));
        plugin.getLogger().info("Le Grinch arrive au village (" + depart.getBlockX() + " " + depart.getBlockY() + " " + depart.getBlockZ() + ")");
    }

    /**
     * Un point du sol à distance-depart blocs des bonhommes, dans une direction au hasard, d'où le chemin jusqu'à eux
     * reste au sol et à l'air libre (pas de mur ni de vide) ; plus près si aucune direction ne va.
     */
    private Location pointDeDepart() {
        Location centre = centre();
        ThreadLocalRandom h = ThreadLocalRandom.current();
        for (double distance = r.distanceDepart(); distance >= 4; distance -= 3) {
            for (int essai = 0; essai < 16; essai++) {
                double a = h.nextDouble(Math.PI * 2);
                double x = centre.getX() + Math.cos(a) * distance, z = centre.getZ() + Math.sin(a) * distance;
                if (cheminLibre(x, z, centre)) {
                    return new Location(centre.getWorld(), x, solOuRien(x, z, centre.getY()), z);
                }
            }
        }
        Location b = devant(bonhommes.get(0), 3);
        return new Location(b.getWorld(), b.getX(), sol(b.getX(), b.getZ(), b.getY()), b.getZ());
    }

    /** Du point (x, z) jusqu'au centre des bonhommes : du sol tous les demi-blocs, sans marche de plus d'un bloc. */
    private boolean cheminLibre(double x, double z, Location centre) {
        double dx = centre.getX() - x, dz = centre.getZ() - z;
        double d = Math.hypot(dx, dz);
        double avant = solOuRien(x, z, centre.getY());
        if (Double.isNaN(avant) || Math.abs(avant - centre.getY()) > 3) {
            return false;
        }
        for (double s = 0.5; s < d - 1.5; s += 0.5) {
            double y = solOuRien(x + dx / d * s, z + dz / d * s, avant);
            if (Double.isNaN(y) || Math.abs(y - avant) > 1.05) {
                return false;
            }
            avant = y;
        }
        return true;
    }

    private Location centre() {
        double x = 0, y = 0, z = 0;
        for (Bonhomme b : bonhommes) {
            x += b.x();
            y += b.y();
            z += b.z();
        }
        int n = bonhommes.size();
        return new Location(bonhommes.get(0).monde(), x / n, y / n, z / n);
    }

    /** Hauteur du sol sous (x, z) près de la hauteur donnée ; la hauteur donnée s'il n'y en a pas. */
    double sol(double x, double z, double pres) {
        double y = solOuRien(x, z, pres);
        return Double.isNaN(y) ? pres : y;
    }

    /**
     * Hauteur du sol sous (x, z), à moins de 2 blocs au-dessus et 4 en dessous de la hauteur donnée (dessus réel des
     * couches de neige et dalles), avec deux blocs d'air au-dessus ; NaN s'il n'y en a pas.
     */
    private double solOuRien(double x, double z, double pres) {
        World w = bonhommes.isEmpty() ? null : bonhommes.get(0).monde();
        if (w == null) {
            return Double.NaN;
        }
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int haut = (int) Math.floor(pres) + 2;
        for (int y = haut; y >= haut - 6; y--) {
            Block b = w.getBlockAt(bx, y, bz);
            boolean couche = b.getType() == org.bukkit.Material.SNOW;
            if ((couche || !b.isPassable()) && w.getBlockAt(bx, y + 1, bz).isPassable()
                    && w.getBlockAt(bx, y + 2, bz).isPassable()) {
                return b.getBoundingBox().getMaxY();
            }
        }
        return Double.NaN;
    }

    /** Vers le prochain bonhomme à voler, ou une promenade autour d'eux. */
    private void allerAuBonhomme() {
        if (etape < ordre.size()) {
            Bonhomme b = bonhommes.get(ordre.get(etape));
            Location devant = devant(b, 1.15);
            grinch.allerVers(devant.getX(), devant.getZ(), r.vitesse());
        } else {
            Location c = centre();
            ThreadLocalRandom h = ThreadLocalRandom.current();
            double a = h.nextDouble(Math.PI * 2), d = h.nextDouble(2, 7);
            grinch.allerVers(c.getX() + Math.cos(a) * d, c.getZ() + Math.sin(a) * d, r.vitesse());
        }
    }

    private static Location devant(Bonhomme b, double d) {
        double a = Math.toRadians(b.lacet);
        return new Location(b.monde(), b.x() - Math.sin(a) * d, b.y(), b.z() + Math.cos(a) * d);
    }

    /** Toutes les ticks pendant le passage : vols, promenade, fuite, départ. */
    private void avancer() {
        if (grinch == null) {
            moment = Moment.RIEN;
            return;
        }
        Grinch.Etat e = grinch.etat();
        if (e == Grinch.Etat.PART) {
            if (grinch.partir()) {
                scene.retirer(grinch);
                grinch = null;
                moment = Moment.RIEN;
                cacherBarre();
            }
            return;
        }
        if (e == Grinch.Etat.ATTRAPE) {
            if (grinch.depuis() >= 40) {
                r.particulesDepart().jouer(grinch.tete());
                grinch.partir();
            }
            return;
        }
        ZonedDateTime maintenant = plugin.horloge().maintenant();
        if (e == Grinch.Etat.FUIT) {
            if (grinch.arrive()) {
                r.particulesDepart().jouer(grinch.tete());
                if (r.sonRire() != null) {
                    r.sonRire().jouer(grinch.position());
                }
                grinch.partir();
            }
            return;
        }
        if (!maintenant.isBefore(fuiteA)) {
            grinch.fuir(depart.getX(), depart.getZ(), r.vitesseFuite());
            terminer(false);
            return;
        }
        if (e == Grinch.Etat.VOLE) {
            if (voleA >= 0 && tick - voleA >= 20) {
                Bonhomme b = bonhommes.get(ordre.get(etape));
                if (b.aSonNez()) {
                    b.nez(false);
                    vols++;
                    grinch.carottes(vols);
                    r.particulesVol().jouer(b.tete());
                    if (r.sonVol() != null) {
                        r.sonVol().jouer(b.tete());
                    }
                }
                voleA = -1;
                etape++;
                grinch.marcher();
                allerAuBonhomme();
            }
            return;
        }
        if (grinch.arrive()) {
            if (etape < ordre.size()) {
                Bonhomme b = bonhommes.get(ordre.get(etape));
                grinch.voler(b.x(), b.z());
                voleA = tick;
            } else {
                allerAuBonhomme();
            }
        }
    }

    /** Un joueur touche le Grinch : le coup compte s'il n'en a pas compté un autre trop récemment. */
    private void touche(Grinch g, Player joueur) {
        if (moment != Moment.ACTIF || attrape || fini || g != grinch) {
            return;
        }
        Participant p = participants.computeIfAbsent(joueur.getUniqueId(), k -> new Participant());
        long intervalle = Math.max(1, Math.round(20 / r.coupsParSeconde()));
        if (tick - p.dernier < intervalle) {
            return;
        }
        p.dernier = tick;
        p.coups++;
        p.pseudo = joueur.getName();
        progres++;
        grinch.touche();
        clicker.clicExterne(joueur, 1);
        if (r.sonCoup() != null) {
            joueur.playSound(g.tete(), r.sonCoup().son(), r.sonCoup().volume(), r.sonCoup().hauteur());
        }
        r.particulesCoup().jouerPour(joueur, g.tete());
        plugin.messages().barre(joueur, "grinch.barre-joueur", "{coups}", String.valueOf(p.coups),
                "{boules}", String.valueOf(boules(p, false)), "{max}", String.valueOf(r.boulesMax()));
        if (progres >= objectif()) {
            attrape = true;
            grinch.attraper();
            terminer(true);
        }
    }

    private int objectif() {
        return Math.max(r.objectifBase(), r.objectifParJoueur() * participants.size());
    }

    private int boules(Participant p, boolean attrapeLe) {
        // Arrondi au-dessus : un seul coup donne déjà une boule, personne ne repart les mains vides
        int b = Math.min(r.boulesMax(), (p.coups + r.coupsParBoule() - 1) / r.coupsParBoule());
        if (attrapeLe && p.coups >= r.coupsMinBonus()) {
            b += r.bonusAttrape();
        }
        return b;
    }

    /** Fin du passage : boules à chacun selon ses coups, annonce, carottes rendues (tout de suite s'il est attrapé). */
    private void terminer(boolean attrapeLe) {
        fini = true;
        int total = 0;
        int joueurs = 0;
        Messages m = plugin.messages();
        for (Map.Entry<UUID, Participant> e : participants.entrySet()) {
            Participant p = e.getValue();
            int b = boules(p, attrapeLe);
            Player j = Bukkit.getPlayer(e.getKey());
            if (b <= 0 || j == null) {
                continue;
            }
            plugin.boules().donner(j, b);
            total += b;
            joueurs++;
            m.envoyer(j, attrapeLe ? "grinch.gain-attrape" : "grinch.gain-fuite", "{coups}", String.valueOf(p.coups),
                    "{boules}", String.valueOf(b));
        }
        Console.executer(plugin.getLogger(), attrapeLe ? r.commandesAttrape() : r.commandesFuite(),
                "{joueurs}", String.valueOf(joueurs), "{boules}", String.valueOf(total));
        if (attrapeLe) {
            rendreCarottes();
        } else {
            nezRetourA = tick + 200;
        }
        cacherBarre();
        plugin.getLogger().info("Grinch " + (attrapeLe ? "attrapé" : "enfui") + " : " + participants.size() + " participant(s), "
                + total + " boule(s) données à " + joueurs + " joueur(s)");
        participants.clear();
        if (grinch == null) {
            moment = Moment.RIEN;
        }
    }

    private void rendreCarottes() {
        for (Bonhomme b : bonhommes) {
            if (!b.aSonNez()) {
                b.nez(true);
                r.particulesVol().jouer(b.tete());
            }
        }
        if (grinch != null) {
            grinch.carottes(0);
        }
    }

    void arreter() {
        if (grinch != null) {
            scene.retirer(grinch);
            grinch = null;
        }
        cacherBarre();
        for (Bonhomme b : bonhommes) {
            b.nez(true);
        }
        moment = Moment.RIEN;
        participants.clear();
    }

    // ---- barre de boss

    private void mettreAJourBarre() {
        if (grinch == null || attrape || grinch.etat() == Grinch.Etat.FUIT || grinch.etat() == Grinch.Etat.PART) {
            return;
        }
        long reste = Math.max(0, Duration.between(plugin.horloge().maintenant(), fuiteA).getSeconds());
        int obj = objectif();
        Component nom = plugin.messages().texte("grinch.barre", "{coups}", String.valueOf(progres), "{objectif}", String.valueOf(obj),
                "{reste}", String.format(Locale.ROOT, "%d:%02d", reste / 60, reste % 60));
        float progresBarre = Math.max(0f, Math.min(1f, progres / (float) obj));
        if (barre == null) {
            barre = BossBar.bossBar(nom, progresBarre, r.couleur(), r.style());
        } else {
            barre.name(nom);
            barre.progress(progresBarre);
        }
        Set<UUID> ici = new HashSet<>();
        for (Player p : joueursDuMonde()) {
            ici.add(p.getUniqueId());
            if (voientBarre.add(p.getUniqueId())) {
                p.showBossBar(barre);
            }
        }
        for (UUID u : List.copyOf(voientBarre)) {
            if (!ici.contains(u)) {
                voientBarre.remove(u);
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    p.hideBossBar(barre);
                }
            }
        }
    }

    private void cacherBarre() {
        if (barre != null) {
            for (UUID u : voientBarre) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    p.hideBossBar(barre);
                }
            }
        }
        voientBarre.clear();
        barre = null;
    }

    private List<Player> joueursDuMonde() {
        return bonhommes.isEmpty() ? List.of() : bonhommes.get(0).monde().getPlayers();
    }

    // ---- lecture de la config

    private static int[] creneau(String s) {
        try {
            String[] p = s.trim().split("-");
            LocalTime a = LocalTime.parse(p[0].trim()), b = LocalTime.parse(p[1].trim());
            return new int[]{a.getHour() * 60 + a.getMinute(), b.getHour() * 60 + b.getMinute()};
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static BossBar.Color couleur(String nom) {
        try {
            return nom == null ? BossBar.Color.GREEN : BossBar.Color.valueOf(nom.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BossBar.Color.GREEN;
        }
    }

    private static BossBar.Overlay style(String nom) {
        if (nom == null) {
            return BossBar.Overlay.NOTCHED_10;
        }
        return switch (nom.trim().toLowerCase(Locale.ROOT)) {
            case "progress" -> BossBar.Overlay.PROGRESS;
            case "notched_6" -> BossBar.Overlay.NOTCHED_6;
            case "notched_12" -> BossBar.Overlay.NOTCHED_12;
            case "notched_20" -> BossBar.Overlay.NOTCHED_20;
            default -> BossBar.Overlay.NOTCHED_10;
        };
    }
}
