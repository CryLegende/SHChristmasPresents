package org.Cry_Legende.sHChristmasPresents.flocons;

import org.Cry_Legende.sHChristmasPresents.SHChristmasPresents;
import org.Cry_Legende.sHChristmasPresents.commun.Textes;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Le seul chemin des gains de Flocons : plafond du jour de la source (avec rendement réduit au-delà), multiplicateurs,
 * journal, versement par le portefeuille, points du sapin, barre d'action. Fil principal seulement.
 */
public final class Flocons {

    /** Source des gains d'un cadeau du village (commandes de village.raretes). */
    private static final String SOURCE_VILLAGE = "village";

    private final SHChristmasPresents plugin;
    private final Comptes comptes;
    private final Multiplicateurs multiplicateurs;
    private final Portefeuille portefeuille;
    /** Flocons de village versés pendant l'ouverture d'un cadeau en cours, par joueur (voir {@link #debutVillage}). */
    private final VersesEnCours versesVillage = new VersesEnCours();
    private volatile Map<String, Source> sources = Map.of();

    public Flocons(SHChristmasPresents plugin, Comptes comptes, Multiplicateurs multiplicateurs, Portefeuille portefeuille) {
        this.plugin = plugin;
        this.comptes = comptes;
        this.multiplicateurs = multiplicateurs;
        this.portefeuille = portefeuille;
    }

    public void configurer(ConfigurationSection section) {
        Map<String, Source> lues = new LinkedHashMap<>();
        if (section != null) {
            for (String id : section.getKeys(false)) {
                lues.put(id, Source.lire(id, section.getConfigurationSection(id)));
            }
        }
        sources = java.util.Collections.unmodifiableMap(lues);
    }

    public Source source(String id) {
        return sources.get(id);
    }

    public Map<String, Source> sources() {
        return sources;
    }

    public Comptes comptes() {
        return comptes;
    }

    public Multiplicateurs multiplicateurs() {
        return multiplicateurs;
    }

    public Portefeuille portefeuille() {
        return portefeuille;
    }

    /**
     * Gain de Flocons.
     *
     * @param horsPhase vrai pour verser même hors de la phase de gains (cadeau d'un joueur, déjà payé)
     * @return Flocons versés (0 hors phase, au-delà d'un plafond à l'arrêt…), -1 si la source est inconnue
     */
    public int gagner(UUID uuid, String pseudo, int montant, String sourceId, boolean horsPhase) {
        Source source = sources.get(sourceId);
        if (source == null) {
            plugin.getLogger().warning("Source de Flocons inconnue : " + sourceId + " (" + pseudo + ", " + montant + ")");
            return -1;
        }
        if (montant <= 0) {
            return 0;
        }
        ZonedDateTime maintenant = plugin.horloge().maintenant();
        boolean gains = plugin.dates().gains(maintenant);
        if (!horsPhase && !gains) {
            plugin.debug("Hors phase de gains : " + pseudo + " +" + montant + " (" + sourceId + ") non versé");
            return 0;
        }
        plugin.fenetres().verifier(maintenant);
        LocalDate jour = maintenant.toLocalDate();
        Comptes.Compte compte = comptes.compte(uuid, pseudo, jour);
        long[] duJour = compte.parSource.computeIfAbsent(sourceId, k -> new long[2]);

        Plafond plafond = source.plafond(montant, duJour[0]);
        double facteur = source.multiplicateurs() ? multiplicateurs.total(uuid) : 1;
        double exact = plafond.effectif() * facteur + compte.restes.getOrDefault(sourceId, 0.0);
        int verse = (int) Math.floor(exact + 1e-9);
        compte.restes.put(sourceId, Math.max(0, exact - verse));

        duJour[0] += montant;
        duJour[1] += verse;
        compte.total += verse;
        comptes.journal(uuid, pseudo, sourceId, montant, verse, facteur, jour, maintenant.toLocalDateTime());
        portefeuille.donner(uuid, pseudo, verse);
        plugin.debug("Gain " + pseudo + " " + sourceId + " base " + montant + " versé " + verse + " (×" + Textes.facteur(facteur) + ")");

        if (gains) {
            // 1 point du sapin pour N Flocons versés (sapin.automatique), plus les points fixes d'une source (format 2.1)
            plugin.sapin().automatique(uuid, pseudo, verse, sourceId);
            int points = source.pointsSapin(montant);
            if (points > 0) {
                plugin.sapin().contribuer(uuid, pseudo, points, false);
            }
        }
        if (SOURCE_VILLAGE.equals(sourceId)) {
            versesVillage.ajouter(uuid, verse);
        }
        Player enLigne = Bukkit.getPlayer(uuid);
        if (enLigne != null) {
            annoncer(enLigne, sourceId, verse, plafond);
        }
        return verse;
    }

    /**
     * Ce que le joueur voit d'un gain : la barre d'action de la source quand quelque chose est versé ; quand le plafond du
     * jour réduit le gain (au-dela entre 0 et 1), la barre « gains réduits » à la place, même si rien n'est versé (les
     * fractions se reportent) ; au premier gain réduit du jour, un message de chat qui dit pourquoi. Une source dont le
     * plafond ne laisse plus rien (au-dela à 0) garde sa barre normale et n'ajoute que le message de chat.
     */
    private void annoncer(Player joueur, String sourceId, int verse, Plafond plafond) {
        var messages = plugin.messages();
        String source = nomSource(sourceId);
        if (plafond.barreReduite()) {
            messages.barre(joueur, "flocons.gains-reduits", "{montant}", verse, "{source}", source, "{pourcent}", plafond.pourcent());
        } else if (verse > 0) {
            String cle = "flocons.gains." + sourceId;
            if (!messages.existe(cle)) {
                cle = "flocons.gains.defaut";
            }
            messages.barre(joueur, cle, "{montant}", verse, "{source}", source);
        }
        if (plafond.message()) {
            messages.envoyer(joueur, "flocons.plafond-atteint", "{source}", source, "{pourcent}", plafond.pourcent());
        } else if (plafond.messageZero()) {
            messages.envoyer(joueur, "flocons.plafond-atteint-zero", "{source}", source, "{pourcent}", plafond.pourcent());
        }
    }

    /**
     * Début d'un cadeau du village : les Flocons de la source village versés à ce joueur à partir de maintenant sont
     * comptés, pour que le titre du cadeau annonce ce que l'ouverture a vraiment rapporté. Fil principal ; à finir par
     * {@link #finVillage(UUID)}.
     */
    public void debutVillage(UUID uuid) {
        versesVillage.debut(uuid);
    }

    /** Fin d'un cadeau du village : Flocons vraiment versés depuis {@link #debutVillage(UUID)} (0 si rien), compte effacé. */
    public int finVillage(UUID uuid) {
        return versesVillage.fin(uuid);
    }

    /** Nom affiché d'une source (messages.yml flocons.sources.&lt;id&gt;). */
    public String nomSource(String id) {
        String cle = "flocons.sources." + id;
        return plugin.messages().existe(cle) ? plugin.messages().brut(cle) : id;
    }

    /** Flocons de base restant avant le plafond du jour, -1 sans plafond. */
    public long restePlafond(UUID uuid, String sourceId, LocalDate jour) {
        Source source = sources.get(sourceId);
        if (source == null || source.plafondJour() <= 0) {
            return -1;
        }
        return Math.max(0, source.plafondJour() - comptes.baseJour(uuid, sourceId, jour));
    }

    /** /flocons : solde, gains du jour par source, ce qui reste avant chaque plafond. */
    public void afficher(Player joueur) {
        var messages = plugin.messages();
        ZonedDateTime maintenant = plugin.horloge().maintenant();
        LocalDate jour = maintenant.toLocalDate();
        UUID uuid = joueur.getUniqueId();
        long solde = portefeuille.solde(joueur);
        messages.envoyer(joueur, "flocons.commande.entete", "{solde}", solde < 0 ? "?" : Textes.nombre(solde),
                "{jour}", Textes.nombre(comptes.verseJour(uuid, jour)), "{total}", Textes.nombre(comptes.total(uuid)));
        if (!plugin.dates().gains(maintenant)) {
            messages.envoyer(joueur, "flocons.commande.hors-phase", "{avent}", Textes.date(plugin.dates().get("avent")),
                    "{fin-gains}", Textes.date(plugin.dates().get("fin-gains")));
            return;
        }
        Map<String, long[]> parSource = comptes.jourParSource(uuid, jour);
        for (Source source : sources.values()) {
            long[] v = parSource.get(source.id());
            if (v == null && source.plafondJour() <= 0) {
                continue;
            }
            long verse = v == null ? 0 : v[1];
            String reste = "";
            if (source.plafondJour() > 0) {
                long restant = restePlafond(uuid, source.id(), jour);
                reste = restant > 0 ? messages.brut("flocons.commande.reste", "{reste}", Textes.nombre(restant))
                        : messages.brut(source.auDela() > 0 ? "flocons.commande.plafond-reduit" : "flocons.commande.plafond-atteint");
            }
            messages.envoyer(joueur, "flocons.commande.ligne", "{source}", nomSource(source.id()),
                    "{verse}", Textes.nombre(verse), "{reste}", reste);
        }
        double facteur = multiplicateurs.total(uuid);
        if (facteur > 1) {
            messages.envoyer(joueur, "flocons.commande.multiplicateur", "{facteur}", Textes.facteur(facteur));
        }
    }

    /** Ligne d'information pour /shchristmaspresents info. */
    public void info(CommandSender cible, UUID uuid, String pseudo) {
        LocalDate jour = plugin.horloge().aujourdhui();
        plugin.messages().envoyer(cible, "admin.info-flocons", "{joueur}", pseudo, "{total}", Textes.nombre(comptes.total(uuid)),
                "{jour}", Textes.nombre(comptes.verseJour(uuid, jour)), "{facteur}", Textes.facteur(multiplicateurs.total(uuid)));
    }
}
