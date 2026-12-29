package fr.example.habilitation.rest;

import org.keycloak.Config;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.services.resource.RealmResourceProvider;
import org.keycloak.services.resource.RealmResourceProviderFactory;

import fr.example.habilitation.HabilitationConfig;

/** Expose l'API sous /realms/{realm}/habilitations. Singleton : ne conserve ni session ni EntityManager. */
public class HabilitationResourceProviderFactory implements RealmResourceProviderFactory {

    /** Segment d'URL de l'API. */
    public static final String ID = "habilitations";

    private HabilitationConfig config;

    @Override
    public void init(Config.Scope scope) {
        config = HabilitationConfig.lire();
    }

    @Override
    public RealmResourceProvider create(KeycloakSession session) {
        return new RealmResourceProvider() {

            @Override
            public Object getResource() {
                return new HabilitationResource(session, config);
            }

            @Override
            public void close() {
                // Rien à libérer
            }
        };
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
        // Rien à faire
    }

    @Override
    public void close() {
        // Rien à libérer
    }

    @Override
    public String getId() {
        return ID;
    }
}
