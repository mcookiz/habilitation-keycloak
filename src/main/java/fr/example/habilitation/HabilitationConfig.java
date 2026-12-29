package fr.example.habilitation;

import java.time.ZoneId;
import java.util.Arrays;

import org.keycloak.Config;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;

import fr.example.habilitation.domain.HabilitationService;
import fr.example.habilitation.domain.Regles;
import fr.example.habilitation.persistence.JpaHabilitationRepository;

/**
 * Configuration unique pour l'API et la politique : {@code <spi name="policy"><provider name="habilitation">}.
 * Une valeur invalide empêche le démarrage.
 */
public final class HabilitationConfig {

    private final ZoneId fuseau;
    private final Regles regles;

    private HabilitationConfig(Config.Scope scope) {
        this.fuseau = ZoneId.of(scope.get("timezone", "Europe/Paris"));
        String[] permissions = scope.getArray("permissions");
        this.regles = new Regles(scope.get("resourceIdPattern", "[0-9]{14}"),
                Arrays.asList(permissions == null ? new String[] {"READ", "UPDATE", "DELETE"} : permissions));
    }

    public static HabilitationConfig lire() {
        return new HabilitationConfig(Config.scope("policy", "habilitation"));
    }

    /** À appeler à chaque requête : l'EntityManager appartient à la session Keycloak. */
    public HabilitationService service(KeycloakSession session) {
        return new HabilitationService(
                new JpaHabilitationRepository(
                        session.getProvider(JpaConnectionProvider.class).getEntityManager(), fuseau),
                regles,
                session.getContext().getRealm().getId());
    }
}
