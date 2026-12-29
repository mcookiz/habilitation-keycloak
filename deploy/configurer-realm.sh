#!/usr/bin/env bash
# Crée le realm de TEST "test" : rôle, applications, utilisateurs, ressource, politique et permission.
# Prérequis : curl et jq. Option --recreer : supprime d'abord le realm "test" existant.
set -euo pipefail

KC=${KC_URL:-http://localhost:8080/auth}
ADMIN_PASSWORD=${KEYCLOAK_ADMIN_PASSWORD:-admin-dev}

TOKEN=$(curl -fsS "$KC/realms/master/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=admin-cli -d username=admin \
    --data-urlencode "password=$ADMIN_PASSWORD" | jq -er .access_token)

get()    { curl -fsS -H "Authorization: Bearer $TOKEN" "$KC/admin/realms$1"; }
post()   { curl -fsS -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
               --data-binary @- "$KC/admin/realms$1"; }
delete() { curl -fsS -X DELETE -H "Authorization: Bearer $TOKEN" "$KC/admin/realms$1"; }

if [ "${1:-}" = "--recreer" ]; then
    delete /test || echo "Aucun realm 'test' à supprimer."
fi

# fullScopeAllowed=false sur les applications métier : le token d'un administrateur qui s'y connecte ne
# contient pas le rôle habilitation-admin, elles ne peuvent donc pas s'en servir contre l'API.
jq -n '
def application($id): {
    clientId: $id, enabled: true, publicClient: false, secret: ($id + "-secret"),
    standardFlowEnabled: false, directAccessGrantsEnabled: true, serviceAccountsEnabled: true,
    fullScopeAllowed: false
};
def autorisations($type): {
    authorizationServicesEnabled: true,
    authorizationSettings: {
        allowRemoteResourceManagement: false, policyEnforcementMode: "ENFORCING", decisionStrategy: "UNANIMOUS",
        scopes: [{name: "read"}, {name: "update"}, {name: "delete"}],
        resources: [{name: $type, type: $type, ownerManagedAccess: false,
                     scopes: [{name: "read"}, {name: "update"}, {name: "delete"}]}],
        policies: []
    }
};
def utilisateur($nom; $roles): {
    username: $nom, enabled: true, realmRoles: $roles,
    credentials: [{type: "password", value: ($nom + "-dev"), temporary: false}]
};
{
    realm: "test", enabled: true, sslRequired: "external",
    roles: {realm: [{name: "habilitation-admin", description: "Administre les habilitations"}]},
    clients: [
        (application("app-demandes") + autorisations("DEMANDE")),
        (application("app-agrements") + autorisations("AGREMENT")),
        (application("admin-habilitations") + {fullScopeAllowed: true})
    ],
    users: [
        utilisateur("alice"; []), utilisateur("bob"; []), utilisateur("chef"; ["habilitation-admin"]),
        {username: "service-account-admin-habilitations", enabled: true,
         serviceAccountClientId: "admin-habilitations", realmRoles: ["habilitation-admin"]}
    ]
}' | post ""

for couple in app-demandes:DEMANDE app-agrements:AGREMENT; do
    CLIENT=$(get "/test/clients?clientId=${couple%%:*}" | jq -er '.[0].id')
    AUTHZ="/test/clients/$CLIENT/authz/resource-server"
    # Par l'API : la console 9.0.3 n'a pas d'écran pour ce type de politique.
    jq -n '{name: "Habilitation", type: "habilitation", logic: "POSITIVE"}' \
        | post "$AUTHZ/policy/habilitation" > /dev/null
    # Une seule permission couvre les trois scopes : le provider lit lui-même le scope demandé.
    jq -n --arg type "${couple##*:}" '{name: ("Accès " + $type), type: "scope", logic: "POSITIVE",
            decisionStrategy: "UNANIMOUS", resources: [$type], scopes: ["read", "update", "delete"],
            policies: ["Habilitation"]}' \
        | post "$AUTHZ/permission/scope" > /dev/null
done

echo
echo "Realm 'test' prêt."
