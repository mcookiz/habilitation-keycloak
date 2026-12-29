package fr.example.habilitation.domain;

/** Une habilitation enregistrée : son identifiant, sa version et son contenu. */
public final class Habilitation {

    private final String id;
    private final long version;
    private final DonneesHabilitation donnees;

    public Habilitation(String id, long version, DonneesHabilitation donnees) {
        this.id = id;
        this.version = version;
        this.donnees = donnees;
    }

    public String getId() {
        return id;
    }

    public long getVersion() {
        return version;
    }

    public DonneesHabilitation getDonnees() {
        return donnees;
    }
}
