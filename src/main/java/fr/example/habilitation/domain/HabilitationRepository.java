package fr.example.habilitation.domain;

import java.util.List;
import java.util.Optional;

/** Accès aux données dont le domaine a besoin. Toutes les opérations sont limitées à un realm. */
public interface HabilitationRepository {

    Optional<Habilitation> chercher(String realmId, String id);

    /** Cherche la combinaison utilisateur, application, objet et permission, active ou révoquée. */
    Optional<Habilitation> chercherCombinaison(String realmId, DonneesHabilitation donnees);

    List<Habilitation> rechercher(String realmId, Filtre filtre);

    /** @throws HabilitationException CONFLIT si la combinaison existe déjà */
    Habilitation creer(String realmId, DonneesHabilitation donnees);

    /** @throws HabilitationException CONFLIT si la version a changé ou si la combinaison existe déjà */
    Habilitation modifier(String realmId, String id, long versionAttendue, DonneesHabilitation donnees);

    void tracer(String realmId, String action, Habilitation etat, Auteur auteur);

    /** Lit la base à chaque appel, sans cache. La date du jour est celle de PostgreSQL. */
    boolean estAutorise(String realmId, String userId, String clientId, String resourceType,
                        String resourceId, String permission);
}
