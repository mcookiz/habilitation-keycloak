package fr.example.habilitation.authorization;

import org.keycloak.representations.idm.authorization.AbstractPolicyRepresentation;

/** Représentation REST de la politique. Elle n'a aucun paramètre propre. */
public class HabilitationPolicyRepresentation extends AbstractPolicyRepresentation {

    @Override
    public String getType() {
        return HabilitationPolicyProviderFactory.ID;
    }
}
