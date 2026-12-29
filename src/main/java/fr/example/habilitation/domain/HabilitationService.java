package fr.example.habilitation.domain;

import static fr.example.habilitation.domain.HabilitationException.Type.CONFLIT;
import static fr.example.habilitation.domain.HabilitationException.Type.INTROUVABLE;
import static fr.example.habilitation.domain.HabilitationException.Type.INVALIDE;

import java.util.List;
import java.util.Optional;

/** Règles métier. Ce paquet n'importe aucune classe org.keycloak : il survivra à la migration. */
public class HabilitationService {

    /** Vérifie que l'utilisateur et l'application existent. Fourni par l'adaptateur Keycloak. */
    public interface Annuaire {

        boolean utilisateurExiste(String userId);

        boolean clientExiste(String clientId);
    }

    private final HabilitationRepository repository;
    private final Regles regles;
    private final String realmId;

    public HabilitationService(HabilitationRepository repository, Regles regles, String realmId) {
        this.repository = repository;
        this.regles = regles;
        this.realmId = realmId;
    }

    public Habilitation creer(DonneesHabilitation donnees, Annuaire annuaire, Auteur auteur) {
        regles.valider(donnees);
        verifierReferences(donnees, annuaire);
        Optional<Habilitation> existante = repository.chercherCombinaison(realmId, donnees);
        if (existante.isPresent()) {
            throw dejaExistante(existante.get());
        }
        Habilitation creee = repository.creer(realmId, donnees);
        repository.tracer(realmId, "CREATION", creee, auteur);
        return creee;
    }

    public Habilitation consulter(String id) {
        return repository.chercher(realmId, id)
                .orElseThrow(() -> new HabilitationException(INTROUVABLE, "Habilitation inconnue"));
    }

    public List<Habilitation> rechercher(Filtre filtre) {
        return repository.rechercher(realmId, filtre);
    }

    public Habilitation modifier(String id, Long version, DonneesHabilitation donnees, Annuaire annuaire,
                                 Auteur auteur) {
        if (version == null) {
            throw new HabilitationException(INVALIDE, "version est obligatoire pour modifier");
        }
        regles.valider(donnees);
        Habilitation actuelle = consulter(id);
        verifierReferences(donnees, annuaire);
        if (!donnees.memeCombinaison(actuelle.getDonnees())) {
            Optional<Habilitation> autre = repository.chercherCombinaison(realmId, donnees);
            if (autre.isPresent()) {
                throw dejaExistante(autre.get());
            }
        }
        Habilitation modifiee = repository.modifier(realmId, id, version, donnees);
        repository.tracer(realmId, "MODIFICATION", modifiee, auteur);
        return modifiee;
    }

    /** Révocation logique : la ligne reste, l'accès est refusé dès le commit. Sans effet si déjà révoquée. */
    public void revoquer(String id, Auteur auteur) {
        Habilitation actuelle = consulter(id);
        if (!actuelle.getDonnees().isEnabled()) {
            return;
        }
        Habilitation revoquee = repository.modifier(realmId, id, actuelle.getVersion(),
                actuelle.getDonnees().revoquee());
        repository.tracer(realmId, "REVOCATION", revoquee, auteur);
    }

    public boolean estAutorise(String userId, String clientId, String resourceType, String resourceId,
                               String permission) {
        return regles.resourceIdValide(resourceId) && regles.permissionValide(permission)
                && repository.estAutorise(realmId, userId, clientId, resourceType, resourceId, permission);
    }

    private static void verifierReferences(DonneesHabilitation donnees, Annuaire annuaire) {
        if (!annuaire.utilisateurExiste(donnees.getUserId())) {
            throw new HabilitationException(INVALIDE, "Utilisateur inconnu dans ce realm");
        }
        if (!annuaire.clientExiste(donnees.getClientId())) {
            throw new HabilitationException(INVALIDE, "Application inconnue dans ce realm");
        }
    }

    private static HabilitationException dejaExistante(Habilitation existante) {
        return new HabilitationException(CONFLIT, "Cette combinaison existe déjà ("
                + (existante.getDonnees().isEnabled() ? "active" : "révoquée")
                + "), à modifier par PUT : " + existante.getId());
    }
}
