package fr.example.habilitation.jpa;

import java.util.Arrays;
import java.util.List;

import org.keycloak.connections.jpa.entityprovider.JpaEntityProvider;

import fr.example.habilitation.persistence.HabilitationAuditEntity;
import fr.example.habilitation.persistence.HabilitationEntity;

/** Ajoute nos entités à l'unité de persistance de Keycloak et notre changelog à ses migrations. */
public class HabilitationJpaEntityProvider implements JpaEntityProvider {

    @Override
    public List<Class<?>> getEntities() {
        return Arrays.asList(HabilitationEntity.class, HabilitationAuditEntity.class);
    }

    @Override
    public String getChangelogLocation() {
        return "META-INF/habilitation-changelog.xml";
    }

    @Override
    public String getFactoryId() {
        return HabilitationJpaEntityProviderFactory.ID;
    }

    @Override
    public void close() {
        // Rien à libérer
    }
}
