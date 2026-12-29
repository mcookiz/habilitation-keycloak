package fr.example.habilitation.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

import fr.example.habilitation.domain.Auteur;
import fr.example.habilitation.domain.Habilitation;

/** Trace d'une modification, écrite dans la même transaction qu'elle. */
@Entity
@Table(name = "HABILITATION_AUDIT")
public class HabilitationAuditEntity {

    @Id
    @Column(name = "ID", length = 36)
    private String id;

    @Column(name = "HABILITATION_ID", nullable = false)
    private String habilitationId;

    @Column(name = "REALM_ID", nullable = false)
    private String realmId;

    @Column(name = "ACTION", nullable = false)
    private String action;

    @Column(name = "AUTHOR_USER_ID", nullable = false)
    private String authorUserId;

    @Column(name = "AUTHOR_CLIENT_ID")
    private String authorClientId;

    @Column(name = "CHANGED_AT", nullable = false)
    private OffsetDateTime changedAt;

    /** Contenu de l'habilitation après la modification. */
    @Column(name = "NEW_STATE", nullable = false)
    private String newState;

    protected HabilitationAuditEntity() {
        // Requis par JPA
    }

    HabilitationAuditEntity(String realmId, String action, Habilitation etat, Auteur auteur) {
        this.id = UUID.randomUUID().toString();
        this.habilitationId = etat.getId();
        this.realmId = realmId;
        this.action = action;
        this.authorUserId = auteur.getUserId();
        this.authorClientId = auteur.getClientId();
        this.changedAt = OffsetDateTime.now();
        this.newState = etat.getDonnees().toString();
    }
}
