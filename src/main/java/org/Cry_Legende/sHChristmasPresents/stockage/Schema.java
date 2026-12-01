package org.Cry_Legende.sHChristmasPresents.stockage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Tables shxmas_*. Chaque ligne porte son année (colonne annee, config annee) : une nouvelle année repart de zéro
 * sans rien effacer. annee = 0 dans shxmas_etat : réglages qui ne dépendent pas de l'année.
 */
final class Schema {

    private static final String SUFFIXE = " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    private static final String[] TABLES = {
            "CREATE TABLE IF NOT EXISTS shxmas_etat ("
                    + "annee SMALLINT NOT NULL, cle VARCHAR(64) NOT NULL, valeur MEDIUMTEXT NOT NULL,"
                    + " maj TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (annee, cle))",
            "CREATE TABLE IF NOT EXISTS shxmas_actions ("
                    + "annee SMALLINT NOT NULL, id VARCHAR(128) NOT NULL, statut VARCHAR(8) NOT NULL,"
                    + " prevue DATETIME NULL, traitee DATETIME NOT NULL, PRIMARY KEY (annee, id))",
            "CREATE TABLE IF NOT EXISTS shxmas_joueurs ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, pseudo VARCHAR(32) NOT NULL,"
                    + " empreinte CHAR(64) NULL, temps_jeu INT NOT NULL DEFAULT 0, bienvenue DATETIME NULL,"
                    + " carte_complete DATETIME NULL, retour DATETIME NULL, multi_perso DOUBLE NOT NULL DEFAULT 1,"
                    + " multi_perso_fin DATETIME NULL, recap DATETIME NULL, premiere_visite DATETIME NULL,"
                    + " maj TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (annee, uuid))",
            "CREATE TABLE IF NOT EXISTS shxmas_gains ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL,"
                    + " pseudo VARCHAR(32) NOT NULL, source VARCHAR(32) NOT NULL, base INT NOT NULL, verse INT NOT NULL,"
                    + " facteur DOUBLE NOT NULL, jour DATE NOT NULL, ts DATETIME(3) NOT NULL, PRIMARY KEY (id),"
                    + " KEY idx_joueur (annee, uuid, jour), KEY idx_source (annee, source))",
            "CREATE TABLE IF NOT EXISTS shxmas_portes ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, porte TINYINT NOT NULL, empreinte CHAR(64) NULL,"
                    + " rattrapage TINYINT(1) NOT NULL DEFAULT 0, ouverte DATETIME NOT NULL,"
                    + " PRIMARY KEY (annee, uuid, porte), KEY idx_empreinte (annee, porte, empreinte))",
            "CREATE TABLE IF NOT EXISTS shxmas_sapin ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, pseudo VARCHAR(32) NOT NULL,"
                    + " total INT NOT NULL DEFAULT 0, jour DATE NULL, part_jour INT NOT NULL DEFAULT 0, offert_jour INT NOT NULL DEFAULT 0,"
                    + " PRIMARY KEY (annee, uuid))",
            "CREATE TABLE IF NOT EXISTS shxmas_compteurs ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, compteur VARCHAR(32) NOT NULL,"
                    + " valeur INT NOT NULL DEFAULT 0, PRIMARY KEY (annee, uuid, compteur))",
            "CREATE TABLE IF NOT EXISTS shxmas_tampons ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, tampon VARCHAR(32) NOT NULL,"
                    + " obtenu DATETIME NOT NULL, PRIMARY KEY (annee, uuid, tampon))",
            "CREATE TABLE IF NOT EXISTS shxmas_achats ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL,"
                    + " pseudo VARCHAR(32) NOT NULL, article VARCHAR(32) NOT NULL, prix INT NOT NULL, jour DATE NOT NULL,"
                    + " ts DATETIME(3) NOT NULL, PRIMARY KEY (id), KEY idx_joueur (annee, uuid))",
            "CREATE TABLE IF NOT EXISTS shxmas_cadeaux ("
                    + "id CHAR(36) NOT NULL, annee SMALLINT NOT NULL, de_uuid CHAR(36) NOT NULL,"
                    + " de_pseudo VARCHAR(32) NOT NULL, a_uuid CHAR(36) NOT NULL, a_pseudo VARCHAR(32) NOT NULL,"
                    + " montant INT NOT NULL, statut VARCHAR(8) NOT NULL, cree DATETIME(3) NOT NULL,"
                    + " livre DATETIME NULL, ouvert DATETIME NULL, PRIMARY KEY (id),"
                    + " KEY idx_receveur (annee, a_uuid), KEY idx_donneur (annee, de_uuid))",
            "CREATE TABLE IF NOT EXISTS shxmas_livraisons ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, type VARCHAR(32) NOT NULL, ref VARCHAR(64) NOT NULL,"
                    + " cree DATETIME NOT NULL, livree DATETIME NULL, PRIMARY KEY (annee, uuid, type, ref))",
            "CREATE TABLE IF NOT EXISTS shxmas_ile ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, jour DATE NOT NULL, trouves INT NOT NULL DEFAULT 0,"
                    + " PRIMARY KEY (annee, uuid, jour))",
            "CREATE TABLE IF NOT EXISTS shxmas_clicker ("
                    + "annee SMALLINT NOT NULL, uuid CHAR(36) NOT NULL, clics INT NOT NULL DEFAULT 0,"
                    + " niveau INT NOT NULL DEFAULT 0, jour DATE NULL, clics_jour INT NOT NULL DEFAULT 0,"
                    + " maj TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (annee, uuid))",
    };

    private Schema() {
    }

    private static final String DEBUT = "CREATE TABLE IF NOT EXISTS ";

    static void creer(Connection connexion, Logger log) throws SQLException {
        try (Statement statement = connexion.createStatement()) {
            for (String table : TABLES) {
                statement.execute(table + SUFFIXE);
                completer(connexion, statement, table, log);
            }
        }
    }

    /**
     * Ajoute à une table déjà créée les colonnes de sa définition qui lui manquent (table d'une version plus ancienne du
     * plugin) : une colonne ajoutée à TABLES arrive toute seule au démarrage, sans toucher aux lignes déjà là.
     */
    private static void completer(Connection connexion, Statement statement, String table, Logger log) throws SQLException {
        int ouvre = table.indexOf('(');
        String nom = table.substring(DEBUT.length(), ouvre).trim();
        Set<String> presentes = new HashSet<>();
        try (PreparedStatement r = connexion.prepareStatement(
                "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?")) {
            r.setString(1, nom);
            try (ResultSet l = r.executeQuery()) {
                while (l.next()) {
                    presentes.add(l.getString(1).toLowerCase(Locale.ROOT));
                }
            }
        }
        if (presentes.isEmpty()) {
            return;
        }
        for (String partie : parties(table.substring(ouvre + 1, table.lastIndexOf(')')))) {
            String colonne = partie.split("\\s+", 2)[0];
            String mot = colonne.toUpperCase(Locale.ROOT);
            if (mot.equals("PRIMARY") || mot.equals("KEY") || mot.equals("INDEX") || mot.equals("UNIQUE")
                    || mot.equals("CONSTRAINT") || mot.equals("FOREIGN") || presentes.contains(colonne.toLowerCase(Locale.ROOT))) {
                continue;
            }
            try {
                statement.execute("ALTER TABLE " + nom + " ADD COLUMN " + partie);
                log.info("Base de données : colonne " + colonne + " ajoutée à " + nom + ".");
            } catch (SQLException e) {
                log.severe("Base de données : colonne " + colonne + " pas ajoutée à " + nom + " (" + e.getMessage() + ").");
            }
        }
    }

    /** Les éléments d'une définition de table, coupés aux virgules hors parenthèses. */
    private static List<String> parties(String corps) {
        List<String> out = new ArrayList<>();
        int profondeur = 0;
        int debut = 0;
        for (int i = 0; i < corps.length(); i++) {
            char c = corps.charAt(i);
            if (c == '(') {
                profondeur++;
            } else if (c == ')') {
                profondeur--;
            } else if (c == ',' && profondeur == 0) {
                out.add(corps.substring(debut, i).trim());
                debut = i + 1;
            }
        }
        out.add(corps.substring(debut).trim());
        return out;
    }
}
