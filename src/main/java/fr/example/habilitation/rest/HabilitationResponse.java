package fr.example.habilitation.rest;

import fr.example.habilitation.domain.DonneesHabilitation;
import fr.example.habilitation.domain.Habilitation;

public class HabilitationResponse {

    public String id;
    public String userId;
    public String clientId;
    public String resourceType;
    public String resourceId;
    public String permission;
    public String validFrom;
    public String validUntil;
    public boolean enabled;
    public long version;

    static HabilitationResponse de(Habilitation h) {
        DonneesHabilitation d = h.getDonnees();
        HabilitationResponse r = new HabilitationResponse();
        r.id = h.getId();
        r.version = h.getVersion();
        r.userId = d.getUserId();
        r.clientId = d.getClientId();
        r.resourceType = d.getResourceType();
        r.resourceId = d.getResourceId();
        r.permission = d.getPermission();
        r.validFrom = d.getValidFrom().toString();
        r.validUntil = d.getValidUntil().toString();
        r.enabled = d.isEnabled();
        return r;
    }
}
