package org.Cry_Legende.sHChristmasPresents.clicker;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.Cry_Legende.sHChristmasPresents.SHChristmasPresents;
import org.Cry_Legende.sHChristmasPresents.commun.Console;
import org.Cry_Legende.sHChristmasPresents.commun.Particules;
import org.Cry_Legende.sHChristmasPresents.commun.Son;
import org.Cry_Legende.sHChristmasPresents.rendu.Scene;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.joml.Vector3f;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * La tempête de neige : chaque heure, de minute-debut pendant duree-minutes (pendant les gains et les phases listées),
 * les clics sur les bonhommes comptent multiplicateur fois. Un nuage se forme au-dessus de chaque bonhomme une minute
 * avant, les flocons tombent, des rafales passent, la neige s'accumule sur les bonhommes, puis ils se secouent. Une
 * barre de boss la montre aux joueurs du monde des bonhommes ; le début est annoncé à tout le serveur par les
 * commandes de config.yml. Fil principal (tâche de 1 tick).
 */
final class Tempete {

    private record Reglages(boolean actif, int minuteDebut, int dureeMinutes, int multiplicateur, List<String> phases,
                            int avantSecondes, List<String> commandesDebut, List<String> commandesFin,
                            BossBar.Color couleur, BossBar.Overlay style, float nuageHauteur, float nuageEchelle,
                            Particules flocons, Particules village, int villageRayon, int rafaleMin, int rafaleMax,
                            Son sonRafale, Particules particulesRafale, Son sonSecousse, Particules particulesSecousse,
                            boolean cielSombre, long heureCiel) {
    }

    private final SHChristmasPresents plugin;
    private final Scene scene;
    private final List<Bonhomme> bonhommes;
    private final Runnable apresFin;
    private Reglages r;

    private boolean active;
    private ZonedDateTime debut;
    private ZonedDateTime fin;
    private ZonedDateTime forceeJusqua;
    private ZonedDateTime suspendueJusqua;
    private String derniereAnnonceAvant = "";
    private String derniereAnnonceDebut = "";
    private final List<Nuage> nuages = new ArrayList<>();
    private final List<Nuage> fondent = new ArrayList<>();
    private boolean nuagesFormes;
    private BossBar barre;
    private final Set<UUID> voientBarre = new HashSet<>();
    private final Set<UUID> cielChange = new HashSet<>();
    private long prochaineRafale;
    private int niveauNeige;
    private long tick;
    private long secousseA = -1;

    Tempete(SHChristmasPresents plugin, Scene scene, List<Bonhomme> bonhommes, Runnable apresFin) {
        this.plugin = plugin;
        this.scene = scene;
        this.bonhommes = bonhommes;
        this.apresFin = apresFin;
    }

    void configurer(ConfigurationSection c) {
        java.util.logging.Logger log = plugin.getLogger();
        r = new Reglages(
                c == null || c.getBoolean("actif", true),
                c == null ? 40 : Math.floorMod(c.getInt("minute-debut", 40), 60),
                c == null ? 10 : Math.max(1, Math.min(59, c.getInt("duree-minutes", 10))),
                c == null ? 2 : Math.max(1, c.getInt("multiplicateur", 2)),
                c == null ? List.of("village") : c.getStringList("phases"),
                c == null ? 60 : Math.max(0, c.getInt("annonce-avant-secondes", 60)),
                c == null ? List.of() : c.getStringList("commandes-debut"),
                c == null ? List.of() : c.getStringList("commandes-fin"),
                couleur(c == null ? null : c.getString("barre.couleur")),
                style(c == null ? null : c.getString("barre.style")),
                c == null ? 3.3f : (float) c.getDouble("nuage.hauteur", 3.3),
                c == null ? 1f : (float) c.getDouble("nuage.echelle", 1.0),
                Particules.lire(c == null ? List.of() : c.getStringList("particules-nuage"), log, "config.yml, tempete.particules-nuage"),
                Particules.lire(c == null ? List.of() : c.getStringList("particules-village"), log, "config.yml, tempete.particules-village"),
                c == null ? 48 : c.getInt("village-rayon", 48),
                c == null ? 8 : Math.max(2, c.getInt("rafales.min-secondes", 8)),
                c == null ? 14 : Math.max(2, c.getInt("rafales.max-secondes", 14)),
                Son.lire(c == null ? null : c.getString("rafales.son")),
                Particules.lire(c == null ? List.of() : c.getStringList("rafales.particules"), log, "config.yml, tempete.rafales.particules"),
                Son.lire(c == null ? null : c.getString("secousse.son")),
                Particules.lire(c == null ? List.of() : c.getStringList("secousse.particules"), log, "config.yml, tempete.secousse.particules"),
                c != null && c.getBoolean("ciel-sombre.actif", false),
                c == null ? 13000 : c.getLong("ciel-sombre.heure", 13000));
    }

    boolean active() {
        return active;
    }

    /** Multiplicateur des clics en ce moment (1 hors tempête). */
    int multiplicateur() {
        return active ? r.multiplicateur() : 1;
    }

    /** Vrai si cette minute de l'heure tombe dans la tempête prévue, marge comprise de chaque côté. */
    boolean dansFenetre(int minute, int marge) {
        if (r == null || !r.actif()) {
            return false;
        }
        int debut = r.minuteDebut() - marge;
        int longueur = r.dureeMinutes() + 2 * marge;
        int ecart = Math.floorMod(minute - debut, 60);
        return longueur >= 60 || ecart < longueur;
    }

    /** Fin de la tempête en cours, ou null. */
    ZonedDateTime fin() {
        return active ? fin : null;
    }

    /** Début de la prochaine tempête prévue (null si désactivée). */
    ZonedDateTime prochaine(ZonedDateTime maintenant) {
        if (!r.actif()) {
            return null;
        }
        ZonedDateTime d = maintenant.truncatedTo(ChronoUnit.HOURS).plusMinutes(r.minuteDebut());
        if (!d.isAfter(maintenant)) {
            d = d.plusHours(1);
        }
        return d;
    }

    /** Lance une tempête tout de suite pour ces minutes (commande du staff). */
    void forcer(int minutes) {
        forceeJusqua = plugin.horloge().maintenant().plusMinutes(Math.max(1, minutes));
        suspendueJusqua = null;
        derniereAnnonceDebut = "";
    }

    /** Arrête la tempête en cours (commande du staff) ; celle de l'heure ne reprend pas avant sa fin prévue. */
    void stopper() {
        ZonedDateTime maintenant = plugin.horloge().maintenant();
        forceeJusqua = null;
        ZonedDateTime[] prevue = fenetre(maintenant);
        suspendueJusqua = prevue != null ? prevue[1] : maintenant;
    }

    /** Début et fin de la tempête de l'heure si on est dedans, sinon null. */
    private ZonedDateTime[] fenetre(ZonedDateTime t) {
        if (!r.actif()) {
            return null;
        }
        ZonedDateTime debut = t.truncatedTo(ChronoUnit.HOURS).plusMinutes(r.minuteDebut());
        if (debut.isAfter(t)) {
            debut = debut.minusHours(1);
        }
        ZonedDateTime finPrevue = debut.plusMinutes(r.dureeMinutes());
        return t.isBefore(finPrevue) ? new ZonedDateTime[]{debut, finPrevue} : null;
    }

    private boolean permise(ZonedDateTime t) {
        return plugin.dates().gains(t) && r.phases().contains(plugin.dates().phase(t).id());
    }

    /** Chaque tick. */
    void tic(long t) {
        tick = t;
        if (r == null) {
            return;
        }
        if (tick % 20 == 0) {
            verifier(plugin.horloge().maintenant());
        }
        if (active) {
            animer();
        } else if (nuagesFormes && !nuages.isEmpty() && tick % 4 == 0) {
            // Nuages formés avant le début : quelques flocons seulement
            for (Nuage n : nuages) {
                flocons(n);
            }
        }
        if (secousseA >= 0 && tick - secousseA == 12) {
            for (Bonhomme b : bonhommes) {
                b.neige(0);
                Location l = b.chapeau();
                r.particulesSecousse().jouer(l);
                if (r.sonSecousse() != null) {
                    r.sonSecousse().jouer(l);
                }
            }
            secousseA = -1;
        }
        fondent.removeIf(n -> {
            if (n.dissoudre(tick)) {
                scene.retirer(n);
                return true;
            }
            return false;
        });
    }

    private void verifier(ZonedDateTime maintenant) {
        boolean forcee = forceeJusqua != null && maintenant.isBefore(forceeJusqua);
        if (forceeJusqua != null && !forcee) {
            forceeJusqua = null;
        }
        ZonedDateTime[] prevue = permise(maintenant) ? fenetre(maintenant) : null;
        if (prevue != null && suspendueJusqua != null && maintenant.isBefore(suspendueJusqua)) {
            prevue = null;
        }
        boolean doit = forcee || prevue != null;
        ZonedDateTime finVoulue = forcee ? forceeJusqua : prevue != null ? prevue[1] : null;
        if (doit && !active) {
            String id = forcee ? "forcee-" + forceeJusqua : prevue[0].toString();
            // Un démarrage du plugin en pleine tempête la reprend sans la réannoncer
            boolean annoncer = !id.equals(derniereAnnonceDebut)
                    && (forcee || Duration.between(prevue[0], maintenant).getSeconds() < 30);
            commencer(finVoulue, annoncer);
            derniereAnnonceDebut = id;
        } else if (!doit && active) {
            terminer();
        } else if (active) {
            fin = finVoulue;
        }
        if (!active) {
            avantTempete(maintenant);
        }
        if (active) {
            mettreAJourBarre(maintenant);
            mettreAJourNeige(maintenant);
        }
    }

    /** Une minute avant : les nuages se forment et le monde des bonhommes est prévenu. */
    private void avantTempete(ZonedDateTime maintenant) {
        ZonedDateTime prochaine = prochaine(maintenant);
        if (prochaine == null || bonhommes.isEmpty() || !permise(prochaine)) {
            return;
        }
        long secondes = Duration.between(maintenant, prochaine).getSeconds();
        if (secondes > r.avantSecondes() || secondes < 0) {
            return;
        }
        if (!nuagesFormes) {
            formerNuages();
        }
        String id = prochaine.toString();
        if (!id.equals(derniereAnnonceAvant)) {
            derniereAnnonceAvant = id;
            for (Player p : joueursDuMonde()) {
                plugin.messages().envoyer(p, "tempete.bientot", "{secondes}", String.valueOf(secondes));
            }
        }
    }

    private void commencer(ZonedDateTime jusqua, boolean annoncer) {
        active = true;
        debut = plugin.horloge().maintenant();
        fin = jusqua;
        niveauNeige = 0;
        if (!nuagesFormes) {
            formerNuages();
        }
        for (Bonhomme b : bonhommes) {
            b.tempete(true);
            b.neige(0);
        }
        prochaineRafale = tick + 60;
        if (annoncer) {
            String minutes = String.valueOf(Math.max(1, Math.round(Duration.between(debut, fin).getSeconds() / 60.0)));
            Console.executer(plugin.getLogger(), r.commandesDebut(), "{multiplicateur}", String.valueOf(r.multiplicateur()),
                    "{minutes}", minutes);
            Title titre = Title.title(plugin.messages().texte("tempete.titre"),
                    plugin.messages().texte("tempete.sous-titre", "{multiplicateur}", String.valueOf(r.multiplicateur()),
                            "{minutes}", minutes),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2500), Duration.ofMillis(700)));
            for (Player p : joueursDuMonde()) {
                p.showTitle(titre);
                plugin.son("tempete-debut", p);
            }
        }
        plugin.getLogger().info("Tempête de neige jusqu'à " + fin.toLocalTime().withNano(0) + " (clics ×" + r.multiplicateur() + ")");
    }

    private void terminer() {
        active = false;
        for (Bonhomme b : bonhommes) {
            b.tempete(false);
            b.secouer();
        }
        secousseA = tick;
        for (Nuage n : nuages) {
            fondent.add(n);
        }
        nuages.clear();
        nuagesFormes = false;
        cacherBarre();
        retablirCiel();
        Console.executer(plugin.getLogger(), r.commandesFin());
        ZonedDateTime suivante = prochaine(plugin.horloge().maintenant());
        String heure = suivante == null ? "" : org.Cry_Legende.sHChristmasPresents.commun.Textes.heure(suivante.toLocalTime());
        for (Player p : joueursDuMonde()) {
            plugin.messages().envoyer(p, "tempete.fin", "{heure}", heure);
        }
        apresFin.run();
        plugin.getLogger().info("Fin de la tempête de neige");
    }

    void arreter() {
        if (active) {
            active = false;
            for (Bonhomme b : bonhommes) {
                b.tempete(false);
                b.neige(0);
            }
        }
        cacherBarre();
        retablirCiel();
        for (Nuage n : nuages) {
            scene.retirer(n);
        }
        for (Nuage n : fondent) {
            scene.retirer(n);
        }
        nuages.clear();
        fondent.clear();
        nuagesFormes = false;
    }

    private void formerNuages() {
        nuagesFormes = true;
        for (Bonhomme b : bonhommes) {
            Location l = b.position().add(0, r.nuageHauteur() * b.echelle(), 0);
            Nuage n = new Nuage(l, ThreadLocalRandom.current().nextInt(360), r.nuageEchelle() * b.echelle(), 64, tick);
            nuages.add(n);
            scene.ajouter(n);
        }
    }

    // ---- pendant la tempête

    private void animer() {
        if (tick % 4 == 0) {
            for (Nuage n : nuages) {
                flocons(n);
            }
        }
        if (tick % 6 == 0 && !r.village().vide() && !bonhommes.isEmpty()) {
            Location centre = bonhommes.get(0).position();
            double r2 = (double) r.villageRayon() * r.villageRayon();
            for (Player p : centre.getWorld().getPlayers()) {
                Location l = p.getLocation();
                if (l.distanceSquared(centre) <= r2) {
                    r.village().jouerPour(p, l.add(0, 5, 0));
                }
            }
        }
        if (tick >= prochaineRafale && !nuages.isEmpty()) {
            ThreadLocalRandom h = ThreadLocalRandom.current();
            prochaineRafale = tick + 20L * h.nextInt(r.rafaleMin(), Math.max(r.rafaleMin(), r.rafaleMax()) + 1);
            int i = h.nextInt(nuages.size());
            double a = h.nextDouble(Math.PI * 2);
            Vector3f dir = new Vector3f((float) Math.cos(a) * 0.35f, 0.05f, (float) Math.sin(a) * 0.35f);
            nuages.get(i).rafale(dir);
            Location l = nuages.get(i).bas();
            r.particulesRafale().jouer(l);
            if (r.sonRafale() != null && i < bonhommes.size()) {
                r.sonRafale().jouer(bonhommes.get(i).tete());
            }
        }
    }

    private void flocons(Nuage n) {
        if (r.flocons().vide()) {
            return;
        }
        Location bas = n.bas();
        for (Player p : bas.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(bas) <= 32 * 32) {
                r.flocons().jouerPour(p, bas);
            }
        }
    }

    /** La neige monte en 4 étapes sur la durée de la tempête. */
    private void mettreAJourNeige(ZonedDateTime maintenant) {
        long total = Math.max(1, Duration.between(debut, fin).getSeconds());
        long reste = Math.max(0, Duration.between(maintenant, fin).getSeconds());
        int niveau = (int) Math.min(4, (total - reste) * 4 / Math.max(1, total) + 1);
        if (niveau != niveauNeige) {
            niveauNeige = niveau;
            for (Bonhomme b : bonhommes) {
                b.neige(0.2f + 0.2f * niveau);
            }
        }
    }

    private void mettreAJourBarre(ZonedDateTime maintenant) {
        long reste = Math.max(0, Duration.between(maintenant, fin).getSeconds());
        long total = Math.max(1, Duration.between(debut, fin).getSeconds());
        Component nom = plugin.messages().texte("tempete.barre", "{multiplicateur}", String.valueOf(r.multiplicateur()),
                "{reste}", String.format(Locale.ROOT, "%d:%02d", reste / 60, reste % 60));
        float progres = Math.max(0f, Math.min(1f, reste / (float) total));
        if (barre == null) {
            barre = BossBar.bossBar(nom, progres, r.couleur(), r.style());
        } else {
            barre.name(nom);
            barre.progress(progres);
        }
        Set<UUID> ici = new HashSet<>();
        for (Player p : joueursDuMonde()) {
            ici.add(p.getUniqueId());
            if (voientBarre.add(p.getUniqueId())) {
                p.showBossBar(barre);
            }
            if (r.cielSombre() && cielChange.add(p.getUniqueId())) {
                p.setPlayerTime(r.heureCiel(), false);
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
        for (UUID u : List.copyOf(cielChange)) {
            if (!ici.contains(u)) {
                cielChange.remove(u);
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    p.resetPlayerTime();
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

    private void retablirCiel() {
        for (UUID u : cielChange) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                p.resetPlayerTime();
            }
        }
        cielChange.clear();
    }

    /** Joueurs du monde des bonhommes. */
    List<Player> joueursDuMonde() {
        if (bonhommes.isEmpty()) {
            return List.of();
        }
        World monde = bonhommes.get(0).monde();
        return monde.getPlayers();
    }

    private static BossBar.Color couleur(String nom) {
        try {
            return nom == null ? BossBar.Color.WHITE : BossBar.Color.valueOf(nom.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BossBar.Color.WHITE;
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
