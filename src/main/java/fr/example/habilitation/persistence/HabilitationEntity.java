package fr.example.habilitation.persistence;

import java.time.LocalDate;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.Version;

import fr.example.habilitation.domain.DonneesHabilitation;
import fr.example.habilitation.domain.Habilitation;

/** Table créée par Liquibase (META-INF/habilitation-changelog.xml), où sont aussi les contraintes. */
@Entity
@Table(name = "HABILITATION")
public class HabilitationEntity {

    @Id
    @Column(name = "ID", length = 36)
    private String id;

    @Version
    @Column(name = "VERSION", nullable = false)
    private long version;

    @Column(name = "REALM_ID", nullable = false, updatable = false)
    private String realmId;

    @Column(name = "USER_ID", nullable = false)
    private String userId;

    @Column(name = "CLIENT_ID", nullable = false)
    private String clientId;

    @Column(name = "RESOURCE_TYPE", nullable = false)
    private String resourceType;

    @Column(name = "RESOURCE_ID", nullable = false)
    private String resourceId;

    @Column(name = "PERMISSION", nullable = false)
    private String permission;

    @Column(name = "VALID_FROM", nullable = false)
    private LocalDate validFrom;

    @Column(name = "VALID_UNTIL", nullable = false)
    private LocalDate validUntil;

    @Column(name = "ENABLED", nullable = false)
    private boolean enabled;

    protected HabilitationEntity() {
        // Requis par JPA
    }

    HabilitationEntity(String id, String realmId, DonneesHabilitation donnees) {
        this.id = id;
        this.realmId = realmId;
        appliquer(donnees);
    }

    final void appliquer(DonneesHabilitation d) {
        userId = d.getUserId();
        clientId = d.getClientId();
        resourceType = d.getResourceType();
        resourceId = d.getResourceId();
        permission = d.getPermission();
        validFrom = d.getValidFrom();
        validUntil = d.getValidUntil();
        enabled = d.isEnabled();
    }

    Habilitation versDomaine() {
        return new Habilitation(id, version, new DonneesHabilitation(userId, clientId, resourceType, resourceId,
                permission, validFrom, validUntil, enabled));
    }

    long getVersion() {
        return version;
    }
}
