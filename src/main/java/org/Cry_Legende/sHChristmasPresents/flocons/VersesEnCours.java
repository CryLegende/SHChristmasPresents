package org.Cry_Legende.sHChristmasPresents.flocons;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flocons versés à un joueur pendant une opération qui se joue d'un trait (l'ouverture d'un cadeau du village, dont les
 * commandes versent les Flocons) : {@link #debut} ouvre le compte, chaque versement s'y ajoute, {@link #fin} rend le
 * total et l'efface. Un joueur sans compte ouvert n'est jamais noté, rien ne reste en mémoire.
 */
final class VersesEnCours {

    private final Map<UUID, Integer> totaux = new ConcurrentHashMap<>();

    void debut(UUID uuid) {
        totaux.put(uuid, 0);
    }

    void ajouter(UUID uuid, int verse) {
        totaux.computeIfPresent(uuid, (k, total) -> total + verse);
    }

    int fin(UUID uuid) {
        Integer total = totaux.remove(uuid);
        return total == null ? 0 : total;
    }

    int ouverts() {
        return totaux.size();
    }
}
