# Extension Habilitation pour Keycloak 9.0.3

Un seul JAR, sans backend supplémentaire :

- une **API REST** pour créer, consulter, modifier et révoquer les habilitations ;
- une **politique** (Policy Provider) qui décide des accès UMA ;
- la **table `HABILITATION`** dans la base de Keycloak, créée au démarrage par Liquibase.

Aucun cache : une révocation est prise en compte par la décision suivante, sur tous les nœuds.

> **Keycloak 9.0.3 est vulnérable à la CVE-2026-18572** : un `claim_token` peut falsifier `kc.time.date_time`. Notre décision ne s'en sert pas, mais les politiques horaires natives, si. Ne pas les utiliser sur ce parcours, et migrer avant toute exposition non maîtrisée.

## Vue d'ensemble

En vert, le code de ce projet ; le reste est fourni par Keycloak ou par vos applications.

```mermaid
flowchart TB
    admin["Application d'administration<br/>rôle habilitation-admin"]
    metier["Application métier<br/>token utilisateur et SIRET"]

    subgraph keycloak["Keycloak 9.0.3"]
        uma["Moteur UMA<br/>vérifie le token utilisateur"]
        subgraph plugin["Notre plugin"]
            rest["API REST<br/>crée, modifie, révoque"]
            politique["Politique<br/>autorise ou refuse"]
            regles["Règles métier et accès aux données"]
        end
        pool["Pool de connexions KeycloakDS"]
    end

    base[("PostgreSQL de Keycloak<br/>HABILITATION, HABILITATION_AUDIT")]

    admin --> rest
    metier --> uma --> politique
    rest --> regles
    politique --> regles
    regles --> pool --> base

    classDef projet fill:#E1F5EE,stroke:#0F6E56,color:#04342C
    class rest,politique,regles projet
```

Le déroulement d'une décision :

```mermaid
flowchart TB
    token{"Le token utilisateur est-il valide ?"}
    app{"L'application s'est-elle authentifiée ?<br/>(secret exigé, Bearer refusé)"}
    demande{"La demande est-elle cohérente ?<br/>(type, permission, format du SIRET)"}
    hab{"Habilitation active aujourd'hui ?<br/>(lue en base, sans cache)"}
    oui["Accès autorisé<br/>HTTP 200, result : true"]
    non["Accès refusé<br/>HTTP 400 ou 403"]

    token -- Oui --> app -- Oui --> demande -- Oui --> hab -- Oui --> oui
    token -- Non --> non
    app -- Non --> non
    demande -- Non --> non
    hab -- "Non, ou panne" --> non

    classDef succes fill:#EAF3DE,stroke:#3B6D11,color:#173404
    classDef echec fill:#FCEBEB,stroke:#A32D2D,color:#501313
    class oui succes
    class non echec
```

Keycloak décide, mais c'est l'application métier qui applique : elle doit poser la question avant chaque action et bloquer en cas de refus.

## Structure

| Paquet | Rôle |
|---|---|
| `domain` | Règles métier, sans aucun import `org.keycloak` |
| `persistence` | Entités JPA et accès aux données |
| `jpa` | Branche les entités et le changelog dans Keycloak |
| `authorization` | Politique UMA |
| `rest` | API d'administration |

## Compiler

```bash
mvn package          # tests du domaine + target/habilitation-keycloak.jar
```

## Déployer

1. **Sauvegarder la base Keycloak.** Si le changelog échoue, Keycloak ne démarre pas.
2. Serveur arrêté, copier le JAR dans `standalone/deployments/`, sur **chaque** nœud. Un déploiement à chaud ne crée pas la table.
3. Démarrer un premier nœud, puis les autres.

Si une table `HABILITATION` a déjà été créée à la main, la renommer avant.

## Configurer le realm

`deploy/configurer-realm.sh` crée un realm de test complet et montre les appels exacts. Pour un realm existant :

1. Créer le rôle realm `habilitation-admin`.
2. Créer un client confidentiel pour l'application d'administration, avec compte de service, et donner le rôle à ce compte.
3. Sur chaque **application métier**, désactiver « Full Scope Allowed ». Sinon, le token d'un administrateur qui s'y connecte contient le rôle, et l'application pourrait appeler l'API à sa place.
4. Pour chaque application, dans « Authorization » : une ressource (nom **et type** `DEMANDE`), les scopes `read`, `update`, `delete`, et « Remote Resource Management » désactivé.
5. Créer la politique `habilitation` par l'API d'administration (la console 9.0.3 n'a pas d'écran pour ce type), puis **une** permission de type *scope* couvrant les trois scopes. Il n'en faut pas trois : le provider lit lui-même le scope demandé.

## API d'administration

Base : `/auth/realms/{realm}/habilitations`. Token Bearer avec le rôle `habilitation-admin`.

| Méthode | Chemin | Effet |
|---|---|---|
| POST | `/` | Créer |
| GET | `/{id}` | Consulter |
| GET | `/?userId=&clientId=&resourceId=&first=0&max=100` | Rechercher (500 au plus) |
| PUT | `/{id}` | Modifier ou réactiver, `version` obligatoire |
| DELETE | `/{id}` | Révoquer : `enabled` passe à `false`, la ligne reste |

```json
{
  "userId": "id Keycloak de l'utilisateur",
  "clientId": "app-demandes",
  "resourceType": "DEMANDE",
  "resourceId": "11111111111111",
  "permission": "UPDATE",
  "validFrom": "2027-02-01",
  "validUntil": "2027-03-31"
}
```

Réponses d'erreur : 400 donnée invalide, 401 token absent ou invalide, 403 rôle manquant, 404 inconnue, 409 doublon ou version dépassée.

Une combinaison utilisateur, application, type, objet et permission n'existe qu'une fois. Après une révocation, on la réactive par `PUT` avec `"enabled": true`, pas par un second `POST`.

Chaque modification est tracée dans `HABILITATION_AUDIT` (auteur, application, date, nouvel état), dans la même transaction.

## Demander une décision

```bash
CONTEXTE=$(printf '{"app.resource.type":["DEMANDE"],"app.resource.siret":["11111111111111"]}' \
    | base64 -w0 | tr '+/' '-_' | tr -d '=')

curl https://sso.example.fr/auth/realms/mon-realm/protocol/openid-connect/token \
    -u "app-demandes:$SECRET" \
    --data-urlencode "grant_type=urn:ietf:params:oauth:grant-type:uma-ticket" \
    --data-urlencode "audience=app-demandes" \
    --data-urlencode "permission=DEMANDE#update" \
    --data-urlencode "subject_token=$TOKEN_UTILISATEUR" \
    --data-urlencode "claim_token=$CONTEXTE" \
    --data-urlencode "claim_token_format=urn:ietf:params:oauth:token-type:jwt" \
    --data-urlencode "response_mode=decision"
```

Réponse : `{"result":true}`, ou HTTP 403. Toute autre réponse doit être traitée comme un refus.

À respecter côté application :

- **Garder `response_mode=decision`.** Sans lui, Keycloak renvoie un token qui conserve la permission jusqu'à son expiration, même après une révocation.
- **Un seul scope par demande.**
- **Lire le SIRET dans sa propre base**, jamais dans la requête du navigateur. Le contexte n'est pas signé : Keycloak fait confiance à l'application authentifiée.

### Ce que protège l'authentification de l'application

Avec un en-tête `Authorization: Bearer`, Keycloak 9.0.3 n'authentifie pas l'application : un utilisateur pourrait envoyer son propre token et le SIRET de son choix. Le provider refuse ces appels. Conséquence : qui détient le secret d'une application peut déclarer n'importe quel contexte en son nom.

## Configuration

Facultative, dans `<spi name="policy"><provider name="habilitation">`. Voir `deploy/habilitation.cli`.

| Propriété | Défaut | Rôle |
|---|---|---|
| `resourceIdPattern` | `[0-9]{14}` | Format accepté pour le SIRET. **À compléter pour les DD** |
| `permissions` | `["READ","UPDATE","DELETE"]` | Permissions acceptées |
| `timezone` | `Europe/Paris` | Fuseau des dates de début et de fin, bornes incluses |

## Diagnostic

L'appelant reçoit toujours le même 403. La raison est dans les journaux, catégorie `fr.example.habilitation.decision`, à raison d'une ligne par décision. Ces lignes contiennent des identifiants d'utilisateurs et des SIRET : prévoir leur durée de conservation.

## Tests de bout en bout

Prérequis : Docker démarré.

```bash
mvn verify -Pe2e
```

Testcontainers démarre PostgreSQL et un vrai Keycloak 9.0.3, y dépose le JAR qui vient d'être construit, crée le realm de test, puis supprime tout à la fin. Un second Keycloak est ajouté pour vérifier la révocation sur un cluster de deux nœuds.

- `mvn package` ne lance que les tests du domaine : il fonctionne sans Docker.
- Le premier lancement télécharge les images. Sur un Mac Apple Silicon, Keycloak 9.0.3 est émulé, donc lent à démarrer.
- Le code est dans `src/test/.../serveur` : `Environnement` prépare les conteneurs, `HabilitationServeurIT` contient les tests.

## Keycloak de test démarré à la main

Pour essayer l'API ou la politique vous-même, sur un Keycloak avec le JAR déployé (`curl` et `jq` nécessaires) :

```bash
KEYCLOAK_ADMIN_PASSWORD=... deploy/configurer-realm.sh
```

Le script et les tests utilisent le même realm, `deploy/realm-test.json`.

## Cluster

Les nœuds doivent former un vrai cluster et avoir la même `frontendUrl` : sinon un token émis par l'un est refusé par l'autre.

Avec la découverte `JDBC_PING` sur PostgreSQL, il faut créer la table `JGROUPSPING` à la main : celle que JGroups essaie de créer utilise un type inconnu de PostgreSQL, et chaque nœud reste alors isolé. Voir `creerTableDecouverte` dans `Environnement`.
