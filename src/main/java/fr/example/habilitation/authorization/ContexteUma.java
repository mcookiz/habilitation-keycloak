package fr.example.habilitation.authorization;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.keycloak.authorization.attribute.Attributes;

/** Lit le contexte métier transmis par l'application dans le claim_token. */
final class ContexteUma {

    static final String RESOURCE_ID = "app.resource.siret";
    static final String RESOURCE_TYPE = "app.resource.type";

    private static final Set<String> ATTENDUS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            RESOURCE_ID, RESOURCE_TYPE,
            // Ajoutés par Keycloak lui-même (DefaultEvaluationContext et KeycloakEvaluationContext)
            "kc.time.date_time", "kc.client.network.ip_address", "kc.client.network.host",
            "kc.client.user_agent", "kc.realm.name", "kc.client.id")));

    private ContexteUma() {
    }

    /** Nom du premier attribut inattendu, ou null. Les claims sont réservés à notre espace app.resource.* */
    static String attributInattendu(Attributes attributs) {
        for (Map.Entry<String, ?> attribut : attributs.toMap().entrySet()) {
            if (!ATTENDUS.contains(attribut.getKey())) {
                return attribut.getKey();
            }
        }
        return null;
    }

    /** Valeur unique, ou null si le claim est absent, multiple ou mal formé. */
    static String valeurUnique(Attributes attributs, String nom) {
        Attributes.Entry valeur = attributs.getValue(nom);
        return valeur == null || valeur.size() != 1 ? null : valeur.asString(0);
    }
}
