package fr.example.habilitation.domain;

/** Qui modifie : le compte et l'application par laquelle il passe. */
public final class Auteur {

    private final String userId;
    private final String clientId;

    public Auteur(String userId, String clientId) {
        this.userId = userId;
        this.clientId = clientId;
    }

    public String getUserId() {
        return userId;
    }

    public String getClientId() {
        return clientId;
    }
}
