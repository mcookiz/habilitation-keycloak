package fr.example.habilitation.jpa;

import org.keycloak.Config;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProvider;
import org.keycloak.connections.jpa.entityprovider.JpaEntityProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;

public class HabilitationJpaEntityProviderFactory implements JpaEntityProviderFactory {

    /** Sert aussi à nommer la table de suivi Liquibase : ne pas changer après le premier déploiement. */
    public static final String ID = "habilitation";

    @Override
    public JpaEntityProvider create(KeycloakSession session) {
        return new HabilitationJpaEntityProvider();
    }

    @Override
    public void init(Config.Scope config) {
        // Aucune configuration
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
