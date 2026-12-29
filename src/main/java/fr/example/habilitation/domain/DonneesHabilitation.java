package fr.example.habilitation.domain;

import java.time.LocalDate;

/** Contenu d'une habilitation : qui, dans quelle application, sur quoi, pour faire quoi et quand. */
public final class DonneesHabilitation {

    private final String userId;
    private final String clientId;
    private final String resourceType;
    private final String resourceId;
    private final String permission;
    private final LocalDate validFrom;
    private final LocalDate validUntil;
    private final boolean enabled;

    public DonneesHabilitation(String userId, String clientId, String resourceType, String resourceId,
                               String permission, LocalDate validFrom, LocalDate validUntil, boolean enabled) {
        this.userId = userId;
        this.clientId = clientId;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.permission = permission;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.enabled = enabled;
    }

    public DonneesHabilitation revoquee() {
        return new DonneesHabilitation(userId, clientId, resourceType, resourceId, permission,
                validFrom, validUntil, false);
    }

    /** Vrai si les deux portent sur la même combinaison utilisateur, application, objet et permission. */
    public boolean memeCombinaison(DonneesHabilitation autre) {
        return userId.equals(autre.userId) && clientId.equals(autre.clientId)
                && resourceType.equals(autre.resourceType) && resourceId.equals(autre.resourceId)
                && permission.equals(autre.permission);
    }

    public String getUserId() {
        return userId;
    }

    public String getClientId() {
        return clientId;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public String getPermission() {
        return permission;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Forme écrite dans l'audit. */
    @Override
    public String toString() {
        return "userId=" + userId + ", clientId=" + clientId + ", resourceType=" + resourceType
                + ", resourceId=" + resourceId + ", permission=" + permission
                + ", validFrom=" + validFrom + ", validUntil=" + validUntil + ", enabled=" + enabled;
    }
}
