package fr.example.habilitation.authorization;

import java.util.List;
import java.util.Locale;

import org.jboss.logging.Logger;
import org.keycloak.authorization.attribute.Attributes;
import org.keycloak.authorization.identity.Identity;
import org.keycloak.authorization.model.Resource;
import org.keycloak.authorization.model.Scope;
import org.keycloak.authorization.permission.ResourcePermission;
import org.keycloak.authorization.policy.evaluation.Evaluation;
import org.keycloak.authorization.policy.provider.PolicyProvider;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.representations.idm.authorization.Logic;

import fr.example.habilitation.HabilitationConfig;

/**
 * Autorise si l'utilisateur du subject_token est habilité, dans l'application appelante, sur l'objet décrit
 * par le contexte. Toute erreur aboutit à un refus. Sans état : partagé entre les requêtes.
 */
public class HabilitationPolicyProvider implements PolicyProvider {

    private static final Logger LOG = Logger.getLogger(HabilitationPolicyProvider.class);
    /** Catégorie dédiée : une ligne par décision, à diriger vers le fichier ou l'outil de votre choix. */
    private static final Logger DECISIONS = Logger.getLogger("fr.example.habilitation.decision");

    private final HabilitationConfig config;

    HabilitationPolicyProvider(HabilitationConfig config) {
        this.config = config;
    }

    @Override
    public void evaluate(Evaluation evaluation) {
        boolean logiqueNegative = evaluation.getPolicy() != null
                && Logic.NEGATIVE.equals(evaluation.getPolicy().getLogic());
        boolean autorise = false;
        if (!logiqueNegative) {
            try {
                autorise = decider(evaluation);
            } catch (Exception e) {
                LOG.error("Erreur pendant l'évaluation d'une habilitation, accès refusé", e);
            }
        }
        // En logique négative, Keycloak inverse l'appel : grant() y produit le refus.
        if (autorise || logiqueNegative) {
            evaluation.grant();
        } else {
            evaluation.deny();
        }
    }

    private boolean decider(Evaluation evaluation) {
        KeycloakSession session = evaluation.getAuthorizationProvider().getKeycloakSession();
        RealmModel realm = session.getContext().getRealm();
        ResourcePermission demande = evaluation.getPermission();
        Attributes contexte = evaluation.getContext().getAttributes();

        ClientModel application = realm.getClientById(demande.getResourceServer().getId());
        ClientModel appelant = session.getContext().getClient();
        if (application == null || appelant == null || !appelant.getId().equals(application.getId())) {
            return refus("l'appelant n'est pas l'application qui porte la ressource");
        }
        // Avec un en-tête Bearer, Keycloak 9.0.3 n'authentifie pas l'application : l'utilisateur pourrait
        // appeler avec son propre token et choisir le SIRET. Seul un appel avec secret (ou clé) est accepté.
        if (appelBearer(session)) {
            return refus("application non authentifiée (en-tête Bearer)");
        }

        String inattendu = ContexteUma.attributInattendu(contexte);
        if (inattendu != null) {
            return refus("claim non autorisé");
        }

        Identity identite = evaluation.getContext().getIdentity();
        UserModel utilisateur = session.users().getUserById(identite.getId(), realm);
        if (utilisateur == null || !utilisateur.isEnabled() || utilisateur.getServiceAccountClientLink() != null) {
            return refus("utilisateur final absent ou inactif");
        }

        // Une ressource créée par un utilisateur peut porter le même nom : seule celle de l'application compte.
        Resource ressource = demande.getResource();
        if (ressource == null || !application.getId().equals(ressource.getOwner())
                || ressource.getType() == null) {
            return refus("ressource absente, sans type, ou non possédée par l'application");
        }
        List<Scope> scopes = demande.getScopes();
        if (scopes == null || scopes.size() != 1) {
            return refus("un seul scope attendu");
        }
        if (!ressource.getType().equals(ContexteUma.valeurUnique(contexte, ContexteUma.RESOURCE_TYPE))) {
            return refus("type du contexte absent ou différent de celui de la ressource");
        }

        String resourceId = ContexteUma.valeurUnique(contexte, ContexteUma.RESOURCE_ID);
        String permission = scopes.get(0).getName().toUpperCase(Locale.ROOT);
        boolean autorise = config.service(session).estAutorise(utilisateur.getId(), application.getClientId(),
                ressource.getType(), resourceId, permission);

        DECISIONS.infof("%s realm=%s user=%s client=%s type=%s resource=%s permission=%s",
                autorise ? "GRANT" : "DENY", realm.getName(), utilisateur.getId(), application.getClientId(),
                ressource.getType(), nettoyer(resourceId), permission);
        return autorise;
    }

    private static boolean appelBearer(KeycloakSession session) {
        List<String> entetes = session.getContext().getRequestHeaders().getRequestHeader("Authorization");
        return entetes != null && entetes.stream()
                .anyMatch(e -> e != null && e.trim().toLowerCase(Locale.ROOT).startsWith("bearer"));
    }

    private static boolean refus(String raison) {
        DECISIONS.infof("DENY %s", raison);
        return false;
    }

    /** La valeur vient de l'appelant : pas de saut de ligne ni de texte sans fin dans les journaux. */
    private static String nettoyer(String valeur) {
        if (valeur == null) {
            return "absent";
        }
        String court = valeur.length() > 40 ? valeur.substring(0, 40) + "..." : valeur;
        return court.replaceAll("[^A-Za-z0-9._-]", "?");
    }

    @Override
    public void close() {
        // Instance partagée : rien à libérer
    }
}
