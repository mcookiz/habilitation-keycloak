package fr.example.habilitation.domain;

/** Critères de recherche. Un critère nul est ignoré. */
public final class Filtre {

    public static final int MAX = 500;

    private final String userId;
    private final String clientId;
    private final String resourceId;
    private final int premier;
    private final int nombre;

    public Filtre(String userId, String clientId, String resourceId, int premier, int nombre) {
        if (premier < 0 || nombre < 1 || nombre > MAX) {
            throw new HabilitationException(HabilitationException.Type.INVALIDE,
                    "first doit être positif ou nul, et max compris entre 1 et " + MAX);
        }
        this.userId = userId;
        this.clientId = clientId;
        this.resourceId = resourceId;
        this.premier = premier;
        this.nombre = nombre;
    }

    public String getUserId() {
        return userId;
    }

    public String getClientId() {
        return clientId;
    }

    public String getResourceId() {
        return resourceId;
    }

    public int getPremier() {
        return premier;
    }

    public int getNombre() {
        return nombre;
    }
}
