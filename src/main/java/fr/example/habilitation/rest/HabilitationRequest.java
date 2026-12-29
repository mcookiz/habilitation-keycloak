package fr.example.habilitation.rest;

/** Corps de POST et PUT. Les dates sont au format yyyy-MM-dd. */
public class HabilitationRequest {

    public String userId;
    public String clientId;
    public String resourceType;
    public String resourceId;
    public String permission;
    public String validFrom;
    public String validUntil;

    /** Facultatif, true par défaut. Un PUT avec true réactive une habilitation révoquée. */
    public Boolean enabled;

    /** Obligatoire pour PUT : version lue avant de modifier. */
    public Long version;
}
