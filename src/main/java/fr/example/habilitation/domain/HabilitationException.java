package fr.example.habilitation.domain;

/** Erreur métier. L'API REST traduit son type en code HTTP. */
public class HabilitationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Type { INVALIDE, INTROUVABLE, CONFLIT }

    private final Type type;

    public HabilitationException(Type type, String message) {
        super(message);
        this.type = type;
    }

    public Type getType() {
        return type;
    }
}
