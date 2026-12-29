package fr.example.habilitation.domain;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Formats acceptés, communs à l'administration et à l'évaluation. */
public final class Regles {

    private static final int LONGUEUR_ID = 255;
    private static final int LONGUEUR_TYPE = 100;

    private final Pattern formatResourceId;
    private final Set<String> permissions;

    public Regles(String formatResourceId, Collection<String> permissions) {
        this.formatResourceId = Pattern.compile(formatResourceId);
        this.permissions = Collections.unmodifiableSet(new HashSet<>(permissions));
    }

    public boolean resourceIdValide(String valeur) {
        return valeur != null && valeur.length() <= LONGUEUR_ID && formatResourceId.matcher(valeur).matches();
    }

    public boolean permissionValide(String valeur) {
        return permissions.contains(valeur);
    }

    void valider(DonneesHabilitation d) {
        exiger(renseigne(d.getUserId(), LONGUEUR_ID), "userId est obligatoire");
        exiger(renseigne(d.getClientId(), LONGUEUR_ID), "clientId est obligatoire");
        exiger(renseigne(d.getResourceType(), LONGUEUR_TYPE), "resourceType est obligatoire (100 caractères au plus)");
        exiger(resourceIdValide(d.getResourceId()), "resourceId n'a pas un format accepté");
        exiger(permissionValide(d.getPermission()), "permission doit valoir l'une de : " + permissions);
        exiger(d.getValidFrom() != null && d.getValidUntil() != null, "validFrom et validUntil sont obligatoires");
        exiger(!d.getValidFrom().isAfter(d.getValidUntil()), "validFrom doit précéder ou égaler validUntil");
    }

    private static boolean renseigne(String valeur, int longueurMax) {
        return valeur != null && !valeur.trim().isEmpty() && valeur.length() <= longueurMax;
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new HabilitationException(HabilitationException.Type.INVALIDE, message);
        }
    }
}
