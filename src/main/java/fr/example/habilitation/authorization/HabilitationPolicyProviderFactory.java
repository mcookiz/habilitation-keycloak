package fr.example.habilitation.authorization;

import org.keycloak.Config;
import org.keycloak.authorization.AuthorizationProvider;
import org.keycloak.authorization.model.Policy;
import org.keycloak.authorization.policy.provider.PolicyProvider;
import org.keycloak.authorization.policy.provider.PolicyProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.representations.idm.authorization.Logic;
import org.keycloak.representations.idm.authorization.PolicyRepresentation;

import fr.example.habilitation.HabilitationConfig;

public class HabilitationPolicyProviderFactory implements PolicyProviderFactory<HabilitationPolicyRepresentation> {

    public static final String ID = "habilitation";

    private PolicyProvider provider;

    @Override
    public void init(Config.Scope config) {
        provider = new HabilitationPolicyProvider(HabilitationConfig.lire());
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
        // Rien à faire
    }

    @Override
    public PolicyProvider create(AuthorizationProvider authorization) {
        return provider;
    }

    @Override
    public PolicyProvider create(KeycloakSession session) {
        return provider;
    }

    @Override
    public void onCreate(Policy policy, HabilitationPolicyRepresentation rep, AuthorizationProvider authorization) {
        refuserLogiqueNegative(rep.getLogic());
    }

    @Override
    public void onUpdate(Policy policy, HabilitationPolicyRepresentation rep, AuthorizationProvider authorization) {
        refuserLogiqueNegative(rep.getLogic());
    }

    @Override
    public void onImport(Policy policy, PolicyRepresentation rep, AuthorizationProvider authorization) {
        refuserLogiqueNegative(rep.getLogic());
    }

    /** Une logique inversée transformerait un refus, voire une panne, en autorisation. */
    private static void refuserLogiqueNegative(Logic logic) {
        if (Logic.NEGATIVE.equals(logic)) {
            throw new IllegalArgumentException("La politique habilitation n'accepte pas la logique NEGATIVE");
        }
    }

    @Override
    public HabilitationPolicyRepresentation toRepresentation(Policy policy, AuthorizationProvider authorization) {
        return new HabilitationPolicyRepresentation();
    }

    @Override
    public Class<HabilitationPolicyRepresentation> getRepresentationType() {
        return HabilitationPolicyRepresentation.class;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getName() {
        return "Habilitation";
    }

    @Override
    public String getGroup() {
        return "Métier";
    }

    /** La console 9.0.3 n'a pas d'écran pour ce type : la politique se crée par l'API d'administration. */
    @Override
    public boolean isInternal() {
        return true;
    }

    @Override
    public void close() {
        // Rien à libérer
    }
}
